package pi4s.otel4s

import cats.effect.{IO, Resource}
import io.opentelemetry.api.common.AttributeKey
import io.opentelemetry.sdk.trace.data.SpanData
import munit.CatsEffectSuite
import org.typelevel.otel4s.oteljava.testkit.OtelJavaTestkit
import pi4s.{HardwareError, Pi}
import pi4s.gpio.{Bias, DigitalInput, DigitalOutput, Level, Pin}
import pi4s.i2c.{I2C, I2cAddress, I2cBus}
import pi4s.mock.{
  MockDigitalInput,
  MockDigitalOutput,
  MockI2C,
  MockPwm,
  MockSpi
}
import pi4s.pwm.{DutyCycle, Pwm, PwmChannel}
import pi4s.spi.{ChipSelect, Spi, SpiBus, SpiConfig, SpiMode}
import scodec.bits.ByteVector

import scala.concurrent.duration.*

class OtelPiSuite extends CatsEffectSuite {

  private val pin     = Pin(24).toOption.get
  private val bus     = I2cBus(1).toOption.get
  private val address = I2cAddress(0x76).toOption.get

  /** A board of mocks, with an I2C device that answers `0x58`. */
  private val board: IO[Pi[IO]] =
    for {
      i2cMock <- MockI2C.make[IO](address)
      _       <- i2cMock.respondWith(ByteVector(0x58))
      spiMock <- MockSpi.make[IO]
      _       <- spiMock.respondWith(ByteVector(0, 0x58))
      pwmMock <- MockPwm.make[IO]
      in      <- MockDigitalInput.make[IO](pin, Level.Low)
    } yield new Pi[IO] {
      def digitalOutput(
          p: Pin,
          initial: Level
      ): Resource[IO, DigitalOutput[IO]] =
        Resource.eval(MockDigitalOutput.make[IO](p, initial))
      def digitalInput(p: Pin, bias: Bias): Resource[IO, DigitalInput[IO]] =
        Resource.pure(in)
      def i2c(b: I2cBus, a: I2cAddress): Resource[IO, I2C[IO]] =
        Resource.pure(i2cMock)
      def spi(b: SpiBus, c: ChipSelect, k: SpiConfig): Resource[IO, Spi[IO]] =
        Resource.pure(spiMock)
      def pwm(c: PwmChannel): Resource[IO, Pwm[IO]] = Resource.pure(pwmMock)
    }

  /** Run `f` on an instrumented board; the spans and the metric names. */
  private def traced(
      f: Pi[IO] => IO[Unit]
  ): IO[(List[SpanData], List[String])] =
    OtelJavaTestkit.inMemory[IO]().use { kit =>
      for {
        tracer  <- kit.tracerProvider.get("test")
        meter   <- kit.meterProvider.get("test")
        pi      <- board.flatMap(OtelPi(_, tracer, meter))
        _       <- f(pi)
        spans   <- kit.finishedSpans
        metrics <- kit.collectMetrics
      } yield (spans, metrics.map(_.getName))
    }

  private def longAttr(span: SpanData, key: String): Option[Long] =
    Option(span.getAttributes.get(AttributeKey.longKey(key))).map(_.toLong)

  test("an I2C call is a span with the bus, the address and the length") {
    traced(pi =>
      pi.i2c(bus, address)
        .use(_.writeRead(ByteVector(0xd0), 1))
        .void
    ).map { (spans, _) =>
      val span = spans.find(_.getName == "pi4s.i2c.writeRead").get
      assertEquals(longAttr(span, "pi4s.i2c.address"), Some(0x76L))
      assertEquals(longAttr(span, "pi4s.i2c.bus"), Some(1L))
      assertEquals(longAttr(span, "pi4s.length"), Some(1L))
      assertEquals(longAttr(span, "pi4s.read_length"), Some(1L))
    }
  }

  test("the bytes are not recorded") {
    traced(pi =>
      pi.i2c(bus, address).use(_.writeRead(ByteVector(0xd0), 1)).void
    ).map { (spans, _) =>
      val values = spans.flatMap(_.getAttributes.asMap.values.toArray.toList)
      assert(!values.exists(_.toString.toLowerCase.contains("d0")))
    }
  }

  test("a call returns what the device answered") {
    board
      .flatMap(b =>
        OtelJavaTestkit.inMemory[IO]().use { kit =>
          for {
            tracer <- kit.tracerProvider.get("t")
            meter  <- kit.meterProvider.get("t")
            pi     <- OtelPi(b, tracer, meter)
            got    <- pi.i2c(bus, address).use(_.read(1))
          } yield got
        }
      )
      .assertEquals(ByteVector(0x58))
  }

  test("a failed call is an error span and counts as a failure") {
    traced(pi =>
      // The mock has no response queued for the second read
      pi.i2c(bus, address)
        .use(d => d.read(1) *> d.read(1))
        .attempt
        .map(r => assert(r.left.exists(_.isInstanceOf[HardwareError])))
    ).map { (spans, metrics) =>
      val reads = spans.filter(_.getName == "pi4s.i2c.read")
      assertEquals(reads.size, 2)
      assert(reads.exists(_.getStatus.getStatusCode.name == "ERROR"))
      assert(metrics.contains("pi4s.operation.failures"))
    }
  }

  test("GPIO, SPI and PWM calls are spans, and the duration is a metric") {
    val config = SpiConfig(SpiMode.Mode0, 1_000_000).toOption.get
    traced(pi =>
      for {
        _ <- pi.digitalOutput(pin, Level.Low).use(_.write(Level.High))
        _ <- pi
          .spi(SpiBus(0).toOption.get, ChipSelect(0).toOption.get, config)
          .use(_.transfer(ByteVector(0x80, 0)))
        _ <- pi
          .pwm(PwmChannel(0, 0).toOption.get)
          .use(_.set(10.millis, DutyCycle(0.5).toOption.get))
      } yield ()
    ).map { (spans, metrics) =>
      val names = spans.map(_.getName).toSet
      assert(
        Set("pi4s.gpio.write", "pi4s.spi.transfer", "pi4s.pwm.set")
          .subsetOf(names),
        names.toString
      )
      assert(metrics.contains("pi4s.operation.duration"))
    }
  }
}

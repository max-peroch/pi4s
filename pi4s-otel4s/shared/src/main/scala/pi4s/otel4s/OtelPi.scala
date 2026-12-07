package pi4s.otel4s

import cats.effect.{Clock, MonadCancelThrow, Resource}
import cats.syntax.all.*
import org.typelevel.otel4s.Attribute
import org.typelevel.otel4s.metrics.Meter
import org.typelevel.otel4s.trace.Tracer
import pi4s.Pi
import pi4s.gpio.{Bias, DigitalInput, DigitalOutput, Edge, Level, Pin}
import pi4s.i2c.{I2C, I2cAddress, I2cBus}
import pi4s.pwm.{DutyCycle, Pwm, PwmChannel}
import pi4s.spi.{ChipSelect, Spi, SpiBus, SpiConfig}
import scodec.bits.ByteVector

import scala.concurrent.duration.FiniteDuration

/** A [[pi4s.Pi]] that reports to OpenTelemetry what its devices do.
  *
  * Traces: one span per call, `pi4s.gpio.write`, `pi4s.i2c.writeRead` and so
  * on, a child of whatever span is current, so a driver's `read` shows the bus
  * transfers it made.
  *
  * Metrics: `pi4s.operation.duration` (ms, by operation and result),
  * `pi4s.operation.failures` (by operation and error type) and
  * `pi4s.gpio.edges` (by pin and direction).
  *
  * Privacy: the bytes sent to or read from a device are never recorded, only
  * their count.
  */
object OtelPi {

  def apply[F[_]: MonadCancelThrow: Clock](
      underlying: Pi[F],
      tracer: Tracer[F],
      meter: Meter[F]
  ): F[Pi[F]] =
    Instruments.make(tracer, meter).map(new Traced(underlying, _))

  private final class Traced[F[_]](
      underlying: Pi[F],
      in: Instruments[F]
  ) extends Pi[F] {

    def digitalOutput(
        pin: Pin,
        initial: Level
    ): Resource[F, DigitalOutput[F]] =
      underlying.digitalOutput(pin, initial).map(out => output(out))

    def digitalInput(pin: Pin, bias: Bias): Resource[F, DigitalInput[F]] =
      underlying.digitalInput(pin, bias).map(input)

    def i2c(bus: I2cBus, address: I2cAddress): Resource[F, I2C[F]] =
      underlying.i2c(bus, address).map(device => i2cDevice(bus, device))

    def spi(
        bus: SpiBus,
        chipSelect: ChipSelect,
        config: SpiConfig
    ): Resource[F, Spi[F]] =
      underlying.spi(bus, chipSelect, config).map { device =>
        val where = Seq(
          Attribute("pi4s.spi.bus", bus.number.toLong),
          Attribute("pi4s.spi.chip_select", chipSelect.number.toLong)
        )
        new Spi[F] {
          def transfer(out: ByteVector): F[ByteVector] =
            in.observe(
              "spi.transfer",
              (Attribute("pi4s.length", out.size) +: where)*
            )(device.transfer(out))
        }
      }

    def pwm(channel: PwmChannel): Resource[F, Pwm[F]] =
      underlying.pwm(channel).map { device =>
        val where = Seq(
          Attribute("pi4s.pwm.chip", channel.chip.toLong),
          Attribute("pi4s.pwm.channel", channel.channel.toLong)
        )
        new Pwm[F] {
          def set(period: FiniteDuration, dutyCycle: DutyCycle): F[Unit] =
            in.observe(
              "pwm.set",
              (Attribute("pi4s.pwm.period_ns", period.toNanos) +:
                Attribute("pi4s.pwm.duty_cycle", dutyCycle.fraction) +:
                where)*
            )(device.set(period, dutyCycle))

          def stop: F[Unit] = in.observe("pwm.stop", where*)(device.stop)
        }
      }

    private def output(out: DigitalOutput[F]): DigitalOutput[F] =
      new DigitalOutput[F] {
        private val where = Attribute("pi4s.gpio.pin", out.pin.offset.toLong)
        def pin: Pin      = out.pin
        def write(level: Level): F[Unit] =
          in.observe(
            "gpio.write",
            where,
            Attribute("pi4s.gpio.level", level.toString)
          )(
            out.write(level)
          )
        def read: F[Level] = in.observe("gpio.read", where)(out.read)
      }

    private def input(device: DigitalInput[F]): DigitalInput[F] =
      new DigitalInput[F] {
        private val where = Attribute("pi4s.gpio.pin", device.pin.offset.toLong)
        def pin: Pin      = device.pin
        def read: F[Level] = in.observe("gpio.read", where)(device.read)
        def edges: fs2.Stream[F, Edge] =
          device.edges.evalTap(edge =>
            in.edges.add(1L, where, Attribute("pi4s.gpio.edge", edge.toString))
          )
      }

    private def i2cDevice(bus: I2cBus, device: I2C[F]): I2C[F] =
      new I2C[F] {
        private val where = Seq(
          Attribute("pi4s.i2c.bus", bus.number.toLong),
          Attribute("pi4s.i2c.address", device.address.value.toLong)
        )
        def address: I2cAddress               = device.address
        def write(bytes: ByteVector): F[Unit] =
          in.observe(
            "i2c.write",
            (Attribute("pi4s.length", bytes.size) +: where)*
          )(
            device.write(bytes)
          )
        def read(length: Int): F[ByteVector] =
          in.observe(
            "i2c.read",
            (Attribute("pi4s.length", length.toLong) +: where)*
          )(device.read(length))
        def writeRead(bytes: ByteVector, readLength: Int): F[ByteVector] =
          in.observe(
            "i2c.writeRead",
            (Attribute("pi4s.length", bytes.size) +:
              Attribute("pi4s.read_length", readLength.toLong) +: where)*
          )(device.writeRead(bytes, readLength))
      }
  }
}

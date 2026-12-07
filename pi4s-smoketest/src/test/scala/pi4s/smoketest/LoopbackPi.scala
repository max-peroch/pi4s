package pi4s.smoketest

import cats.effect.{FiberIO, IO, Ref, Resource}
import cats.syntax.all.*
import pi4s.{HardwareError, Pi}
import pi4s.gpio.{Bias, DigitalInput, DigitalOutput, Level, Pin}
import pi4s.i2c.{I2C, I2cAddress, I2cBus}
import pi4s.mock.{MockDigitalInput, MockDigitalOutput, MockPwm}
import pi4s.pwm.{DutyCycle, Pwm, PwmChannel}
import pi4s.spi.{ChipSelect, Spi, SpiBus, SpiConfig}
import scala.concurrent.duration.*

/** A board for the checks to run on: the jumpers can be there or not, and the
  * sensors answer what a test queued. An output that is jumpered drives its
  * input, and a PWM that is jumpered makes edges on its input, as the real ones
  * do.
  */
final class LoopbackPi private (
    links: Map[Pin, MockDigitalInput[IO]],
    inputs: Map[Pin, MockDigitalInput[IO]],
    i2cDevices: Map[I2cAddress, I2C[IO]],
    spiDevice: Spi[IO],
    pwmInput: Option[MockDigitalInput[IO]]
) extends Pi[IO] {

  def digitalOutput(pin: Pin, initial: Level): Resource[IO, DigitalOutput[IO]] =
    Resource
      .eval(MockDigitalOutput.make[IO](pin, initial))
      .map(out => new LoopbackPi.LinkedOutput(out, links.get(pin)))

  def digitalInput(pin: Pin, bias: Bias): Resource[IO, DigitalInput[IO]] =
    Resource.eval(
      inputs.get(pin).fold(MockDigitalInput.make[IO](pin, Level.Low))(IO.pure)
    )

  def i2c(bus: I2cBus, address: I2cAddress): Resource[IO, I2C[IO]] =
    i2cDevices
      .get(address)
      .fold(
        Resource.raiseError[IO, I2C[IO], Throwable](
          HardwareError.CallFailed("ioctl(I2C_RDWR)", 121, "Remote I/O error")
        )
      )(device => Resource.pure[IO, I2C[IO]](device))

  def spi(
      bus: SpiBus,
      chipSelect: ChipSelect,
      config: SpiConfig
  ): Resource[IO, Spi[IO]] =
    Resource.pure(spiDevice)

  def pwm(channel: PwmChannel): Resource[IO, Pwm[IO]] =
    pwmInput match {
      case Some(input) =>
        Resource
          .make(Ref.of[IO, Option[FiberIO[Unit]]](None))(running =>
            running.getAndSet(None).flatMap(_.traverse_(_.cancel))
          )
          .map(new LoopbackPi.SimulatedPwm(input, _))
      case None => Resource.eval(MockPwm.make[IO])
    }
}

object LoopbackPi {

  /** A board wired as `wiring` says, or without the GPIO jumper, or the PWM
    * one.
    */
  def make(
      wiring: Wiring,
      gpioJumpered: Boolean,
      pwmJumpered: Boolean,
      i2cDevices: Map[I2cAddress, I2C[IO]],
      spiDevice: Spi[IO]
  ): IO[LoopbackPi] =
    (
      MockDigitalInput.make[IO](wiring.gpioIn, Level.Low),
      MockDigitalInput.make[IO](wiring.pwmIn, Level.Low)
    ).mapN { (gpioIn, pwmIn) =>
      new LoopbackPi(
        links = if (gpioJumpered) Map(wiring.gpioOut -> gpioIn) else Map.empty,
        inputs = Map(wiring.gpioIn -> gpioIn, wiring.pwmIn -> pwmIn),
        i2cDevices = i2cDevices,
        spiDevice = spiDevice,
        pwmInput = if (pwmJumpered) Some(pwmIn) else None
      )
    }

  private final class LinkedOutput(
      out: MockDigitalOutput[IO],
      input: Option[MockDigitalInput[IO]]
  ) extends DigitalOutput[IO] {
    def pin: Pin = out.pin

    def write(level: Level): IO[Unit] =
      out.write(level) >> input.traverse_(_.drive(level))

    def read: IO[Level] = out.read
  }

  /** High for the duty cycle of each period, then Low, on the input, until
    * stopped.
    */
  private final class SimulatedPwm(
      input: MockDigitalInput[IO],
      running: Ref[IO, Option[FiberIO[Unit]]]
  ) extends Pwm[IO] {

    def set(period: FiniteDuration, dutyCycle: DutyCycle): IO[Unit] = {
      val high = (period.toNanos * dutyCycle.fraction).toLong.nanos
      val low  = period - high
      val loop = (input.drive(Level.High) >> IO.sleep(high) >> input.drive(
        Level.Low
      ) >> IO.sleep(low)).foreverM.void
      stop >> loop.start.flatMap(fiber => running.set(Some(fiber)))
    }

    def stop: IO[Unit] =
      running.getAndSet(None).flatMap(_.traverse_(_.cancel)) >> input.drive(
        Level.Low
      )
  }
}

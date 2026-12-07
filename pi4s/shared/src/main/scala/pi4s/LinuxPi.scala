package pi4s

import cats.effect.{IO, Resource}
import pi4s.gpio.{
  Bias,
  DigitalInput,
  DigitalOutput,
  Gpio,
  Level,
  LinuxGpio,
  Pin
}
import pi4s.i2c.{I2C, I2cAddress, I2cBus, LinuxI2c}
import pi4s.pwm.{LinuxPwm, Pwm, PwmChannel}
import pi4s.spi.{ChipSelect, LinuxSpi, Spi, SpiBus, SpiConfig}

/** A Raspberry Pi, through the kernel's interfaces: with Scala Native's
  * `extern` calls on Scala Native, and with FFM on the JVM.
  */
final class LinuxPi private (gpio: Gpio[IO]) extends Pi[IO] {

  def digitalOutput(pin: Pin, initial: Level): Resource[IO, DigitalOutput[IO]] =
    gpio.digitalOutput(pin, initial)

  def digitalInput(pin: Pin, bias: Bias): Resource[IO, DigitalInput[IO]] =
    gpio.digitalInput(pin, bias)

  def i2c(bus: I2cBus, address: I2cAddress): Resource[IO, I2C[IO]] =
    LinuxI2c.i2c(bus, address)

  def spi(
      bus: SpiBus,
      chipSelect: ChipSelect,
      config: SpiConfig
  ): Resource[IO, Spi[IO]] =
    LinuxSpi.spi(bus, chipSelect, config)

  def pwm(channel: PwmChannel): Resource[IO, Pwm[IO]] =
    LinuxPwm.pwm(channel)
}

object LinuxPi {

  /** The Pi whose GPIO chip is the header's, found by its label. */
  def detect: IO[Pi[IO]] = LinuxGpio.detect.map(new LinuxPi(_))

  /** The Pi whose GPIO chip is at `gpioChipPath`, such as `/dev/gpiochip4`. */
  def apply(gpioChipPath: String): Pi[IO] = new LinuxPi(
    LinuxGpio.chip(gpioChipPath)
  )
}

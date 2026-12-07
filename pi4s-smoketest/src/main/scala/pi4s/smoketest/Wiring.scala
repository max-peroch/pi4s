package pi4s.smoketest

import pi4s.gpio.Pin
import pi4s.i2c.{I2cAddress, I2cBus}
import pi4s.pwm.PwmChannel
import pi4s.spi.{ChipSelect, SpiBus}

/** What is connected to what. Pins are the numbers of the chip's lines, which
  * are the BCM numbers of the header.
  *
  * The defaults are the loopbacks of Pi4J's smoke test, so a board wired for it
  * works here: GPIO 24 to GPIO 25, and PWM on GPIO 18 to GPIO 23.
  */
final case class Wiring(
    gpioOut: Pin,
    gpioIn: Pin,
    pwmChannel: PwmChannel,
    pwmIn: Pin,
    i2cBus: I2cBus,
    bmp280Address: I2cAddress,
    spiBus: SpiBus,
    spiChipSelect: ChipSelect
) {

  /** The jumpers and the sensor to wire, as text. */
  def describe: String =
    List(
      "Jumpers, between the header's pins (BCM numbers):",
      s"  GPIO ${gpioOut.offset}  <--->  GPIO ${gpioIn.offset}      the output drives the input",
      s"  PWM chip ${pwmChannel.chip} channel ${pwmChannel.channel}  <--->  GPIO ${pwmIn.offset}      the PWM output drives an input",
      "      (GPIO 18 is what `dtoverlay=pwm` gives by default; pass --pwm-chip, --pwm-channel",
      "       and --pwm-in for what yours gives)",
      "",
      "A BMP280 or BME280 breakout, on the buses:",
      f"  I2C: bus ${i2cBus.number}, at 0x${bmp280Address.value}%02x  (SDA, SCL; SDO low is 0x76, high is 0x77)",
      s"  SPI: bus ${spiBus.number}, chip select ${spiChipSelect.number}  (MOSI, MISO, SCLK, CE${spiChipSelect.number})",
      "  One breakout cannot use both: its CSB pin high is I2C, low is SPI. Use two, or run",
      "  --only=i2c-bmp280-id and --only=spi-bmp280-id with the board wired for each.",
      "",
      "Optional, for a board you have: --tsl2561=0x39 and --mma8451=0x1d."
    ).mkString("\n")
}

object Wiring {

  val default: Either[String, Wiring] =
    for {
      gpioOut <- Pin(24)
      gpioIn  <- Pin(25)
      channel <- PwmChannel(0, 0)
      pwmIn   <- Pin(23)
      bus     <- I2cBus(1)
      address <- I2cAddress(0x76)
      spiBus  <- SpiBus(0)
      cs      <- ChipSelect(0)
    } yield Wiring(gpioOut, gpioIn, channel, pwmIn, bus, address, spiBus, cs)
}

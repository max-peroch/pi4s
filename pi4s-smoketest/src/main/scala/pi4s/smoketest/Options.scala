package pi4s.smoketest

import cats.syntax.all.*
import pi4s.gpio.Pin
import pi4s.i2c.{I2cAddress, I2cBus}
import pi4s.pwm.PwmChannel
import pi4s.spi.{ChipSelect, SpiBus}
import scala.util.Try

/** The command line: the wiring, which checks to run, and what to do. */
final case class Options(
    mode: Mode,
    wiring: Wiring,
    only: Option[Set[String]],
    tsl2561: Option[I2cAddress],
    mma8451: Option[I2cAddress]
)

object Options {

  val usage: String =
    """Usage: pi4s-smoketest [options]
      |
      |Runs checks on a Raspberry Pi and prints a pass/fail for each. It needs the jumpers and
      |the sensor board that --wiring describes. The exit code is 1 if a check failed.
      |
      |  --wiring            describe the jumpers and the sensor board, and stop
      |  --list              list the checks, and stop
      |  --only=a,b          run only these checks
      |  --help              this text
      |
      |Wiring (BCM numbers; a number may be 0x-hex):
      |  --gpio-out=24 --gpio-in=25         an output jumpered to an input
      |  --pwm-chip=0 --pwm-channel=0       the PWM channel, and
      |  --pwm-in=23                        the input its output is jumpered to
      |  --i2c-bus=1 --bmp280-address=0x76  a BMP280 or BME280 on I2C
      |  --spi-bus=0 --spi-cs=0             a BMP280 or BME280 on SPI
      |
      |Optional boards, checked only when given their I2C address:
      |  --tsl2561=0x39   --mma8451=0x1d""".stripMargin

  private val known = Set(
    "wiring",
    "list",
    "help",
    "only",
    "gpio-out",
    "gpio-in",
    "pwm-chip",
    "pwm-channel",
    "pwm-in",
    "i2c-bus",
    "bmp280-address",
    "spi-bus",
    "spi-cs",
    "tsl2561",
    "mma8451"
  )

  def parse(args: List[String]): Either[String, Options] =
    for {
      defaults <- Wiring.default
      given_   <- keyed(args)
      _        <- given_.keys.toList
        .filterNot(known)
        .headOption
        .toLeft(())
        .leftMap(unknown => s"Unknown option --$unknown (try --help)")
      gpioOut <- number(given_, "gpio-out").flatMap(_.traverse(Pin(_)))
      gpioIn  <- number(given_, "gpio-in").flatMap(_.traverse(Pin(_)))
      pwmIn   <- number(given_, "pwm-in").flatMap(_.traverse(Pin(_)))
      chip    <- number(given_, "pwm-chip")
      channel <- number(given_, "pwm-channel")
      pwm     <- (
        chip.getOrElse(defaults.pwmChannel.chip),
        channel.getOrElse(defaults.pwmChannel.channel)
      ) match {
        case (c, ch) => PwmChannel(c, ch)
      }
      bus     <- number(given_, "i2c-bus").flatMap(_.traverse(I2cBus(_)))
      address <- number(given_, "bmp280-address").flatMap(
        _.traverse(I2cAddress(_))
      )
      spiBus <- number(given_, "spi-bus").flatMap(_.traverse(SpiBus(_)))
      cs     <- number(given_, "spi-cs").flatMap(_.traverse(ChipSelect(_)))
      tsl    <- number(given_, "tsl2561").flatMap(_.traverse(I2cAddress(_)))
      mma    <- number(given_, "mma8451").flatMap(_.traverse(I2cAddress(_)))
    } yield Options(
      mode = modeOf(given_),
      wiring = Wiring(
        gpioOut.getOrElse(defaults.gpioOut),
        gpioIn.getOrElse(defaults.gpioIn),
        pwm,
        pwmIn.getOrElse(defaults.pwmIn),
        bus.getOrElse(defaults.i2cBus),
        address.getOrElse(defaults.bmp280Address),
        spiBus.getOrElse(defaults.spiBus),
        cs.getOrElse(defaults.spiChipSelect)
      ),
      only = given_
        .get("only")
        .map(_.split(',').map(_.trim).filter(_.nonEmpty).toSet),
      tsl2561 = tsl,
      mma8451 = mma
    )

  private def modeOf(given_ : Map[String, String]): Mode =
    if (given_.contains("help")) Mode.Help
    else if (given_.contains("wiring")) Mode.ShowWiring
    else if (given_.contains("list")) Mode.ListChecks
    else Mode.Run

  /** `--key=value` and `--flag`, by key. */
  private def keyed(args: List[String]): Either[String, Map[String, String]] =
    args
      .traverse {
        case s"--$key=$value" => Right(key -> value)
        case s"--$flag"       => Right(flag -> "")
        case other => Left(s"Unexpected argument $other (try --help)")
      }
      .map(_.toMap)

  /** A number, in decimal or as `0x` hex, if the option is there. */
  private def number(
      given_ : Map[String, String],
      key: String
  ): Either[String, Option[Int]] =
    given_.get(key).traverse { text =>
      val parsed =
        if (text.startsWith("0x"))
          Try(Integer.parseInt(text.drop(2), 16)).toOption
        else text.toIntOption
      parsed.toRight(s"--$key is a number, not `$text`")
    }
}

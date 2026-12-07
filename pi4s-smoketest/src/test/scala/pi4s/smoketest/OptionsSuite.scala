package pi4s.smoketest

import munit.FunSuite

class OptionsSuite extends FunSuite {

  private def parsed(args: String*): Options =
    Options.parse(args.toList).fold(message => fail(message), identity)

  test("the defaults are the wiring of Pi4J's smoke test") {
    val wiring = parsed().wiring
    assertEquals(wiring.gpioOut.offset, 24)
    assertEquals(wiring.gpioIn.offset, 25)
    assertEquals(wiring.pwmIn.offset, 23)
    assertEquals((wiring.pwmChannel.chip, wiring.pwmChannel.channel), (0, 0))
    assertEquals(wiring.i2cBus.number, 1)
    assertEquals(wiring.bmp280Address.value, 0x76)
    assertEquals((wiring.spiBus.number, wiring.spiChipSelect.number), (0, 0))
  }

  test("with no argument it runs every check, and no optional board") {
    val options = parsed()
    assertEquals(options.mode, Mode.Run)
    assertEquals(options.only, None)
    assertEquals(options.tsl2561, None)
    assertEquals(options.mma8451, None)
  }

  test("an option sets what it names, and nothing else") {
    val wiring = parsed(
      "--gpio-out=5",
      "--gpio-in=6",
      "--pwm-chip=2",
      "--pwm-channel=1",
      "--pwm-in=7"
    ).wiring
    assertEquals(
      (wiring.gpioOut.offset, wiring.gpioIn.offset, wiring.pwmIn.offset),
      (5, 6, 7)
    )
    assertEquals((wiring.pwmChannel.chip, wiring.pwmChannel.channel), (2, 1))
    assertEquals(wiring.i2cBus.number, 1)
  }

  test("a number may be hexadecimal") {
    assertEquals(
      parsed("--bmp280-address=0x77").wiring.bmp280Address.value,
      0x77
    )
    assertEquals(parsed("--tsl2561=0x39").tsl2561.map(_.value), Some(0x39))
    assertEquals(parsed("--mma8451=0x1d").mma8451.map(_.value), Some(0x1d))
  }

  test("--only is a set of names") {
    assertEquals(
      parsed("--only=gpio-edges, pwm-edges").only,
      Some(Set("gpio-edges", "pwm-edges"))
    )
  }

  test("the flags choose what to do, and --help wins") {
    assertEquals(parsed("--list").mode, Mode.ListChecks)
    assertEquals(parsed("--wiring").mode, Mode.ShowWiring)
    assertEquals(parsed("--help", "--list").mode, Mode.Help)
  }

  test("an option that is not known is refused, by name") {
    assert(Options.parse(List("--bogus")).left.exists(_.contains("--bogus")))
  }

  test("an argument that is not an option is refused") {
    assert(Options.parse(List("gpio-edges")).isLeft)
  }

  test("a number that is not a number is refused, by option") {
    assert(
      Options
        .parse(List("--gpio-out=high"))
        .left
        .exists(_.contains("--gpio-out"))
    )
    assert(Options.parse(List("--bmp280-address=0xzz")).isLeft)
  }

  test("a value that the type refuses is refused with its reason") {
    assert(Options.parse(List("--gpio-out=-1")).isLeft)
    assert(
      Options
        .parse(List("--bmp280-address=0x80"))
        .left
        .exists(_.contains("7 bits"))
    )
    assert(Options.parse(List("--pwm-channel=-1")).isLeft)
  }
}

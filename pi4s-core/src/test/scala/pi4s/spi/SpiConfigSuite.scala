package pi4s.spi

import munit.FunSuite

class SpiConfigSuite extends FunSuite {

  test("a speed that is not positive is refused") {
    assert(SpiConfig(SpiMode.Mode0, 0).isLeft)
    assert(SpiConfig(SpiMode.Mode0, -1).isLeft)
  }

  test("a positive speed is kept, with its mode") {
    val config =
      SpiConfig(SpiMode.Mode3, 500000).fold(message => fail(message), identity)
    assertEquals(config.mode, SpiMode.Mode3)
    assertEquals(config.maxSpeedHz, 500000)
  }

  test("two configs of the same mode and speed are equal") {
    val make = () =>
      SpiConfig(SpiMode.Mode1, 1000).fold(message => fail(message), identity)
    assertEquals(make(), make())
    assertEquals(make().hashCode, make().hashCode)
  }

  test("a config of another speed or mode is not equal") {
    val config = (mode: SpiMode, speed: Int) =>
      SpiConfig(mode, speed).fold(message => fail(message), identity)
    assertNotEquals(config(SpiMode.Mode1, 1000), config(SpiMode.Mode1, 2000))
    assertNotEquals(config(SpiMode.Mode1, 1000), config(SpiMode.Mode2, 1000))
  }
}

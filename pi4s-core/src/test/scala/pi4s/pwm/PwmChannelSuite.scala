package pi4s.pwm

import munit.FunSuite

class PwmChannelSuite extends FunSuite {

  test("a negative chip or channel is refused") {
    assert(PwmChannel(-1, 0).isLeft)
    assert(PwmChannel(0, -1).isLeft)
  }

  test("a chip and channel are kept, and equal when the same") {
    val make = (chip: Int, channel: Int) =>
      PwmChannel(chip, channel).fold(message => fail(message), identity)
    assertEquals(make(2, 1).chip, 2)
    assertEquals(make(2, 1).channel, 1)
    assertEquals(make(2, 1), make(2, 1))
    assertNotEquals(make(2, 1), make(2, 0))
  }
}

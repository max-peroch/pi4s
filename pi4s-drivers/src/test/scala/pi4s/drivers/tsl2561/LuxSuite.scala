package pi4s.drivers.tsl2561

import munit.FunSuite

/** Worked by hand from the datasheet's integer algorithm: for 1000 and 100
  * counts at 16x and 402 ms the ratio is 0.1, in the first line of the table,
  * so lux is about 0.0304 * 1000 - 0.0272 * 100 = 27.7.
  */
class LuxSuite extends FunSuite {

  test("no light is no lux") {
    assertEquals(
      Lux.calculate(Reading(0, 0), Gain.X16, IntegrationTime.Ms402),
      Some(0)
    )
  }

  test("a reading in the first line of the table") {
    assertEquals(
      Lux.calculate(Reading(1000, 100), Gain.X16, IntegrationTime.Ms402),
      Some(28)
    )
  }

  test("at 1x gain the same counts are 16 times brighter") {
    assertEquals(
      Lux.calculate(Reading(1000, 100), Gain.X1, IntegrationTime.Ms402),
      Some(443)
    )
  }

  test("more infrared than the table has is no lux") {
    assertEquals(
      Lux.calculate(Reading(100, 500), Gain.X16, IntegrationTime.Ms402),
      Some(0)
    )
  }

  test("a saturated channel says nothing about the light") {
    assertEquals(
      Lux.calculate(Reading(65535, 100), Gain.X16, IntegrationTime.Ms402),
      None
    )
    assertEquals(
      Lux.calculate(Reading(100, 5000), Gain.X16, IntegrationTime.Ms14),
      None
    )
    assertEquals(
      Lux.calculate(Reading(37001, 0), Gain.X16, IntegrationTime.Ms101),
      None
    )
  }

  test("a channel at the threshold is not yet saturated") {
    assert(
      Lux.calculate(Reading(4900, 0), Gain.X16, IntegrationTime.Ms14).isDefined
    )
  }
}

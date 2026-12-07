package pi4s.smoketest

import munit.FunSuite

class ReportSuite extends FunSuite {

  private def check(name: String): Check = Check(name, "", Check.Plan.Skip(""))

  private val results = List(
    check("gpio")      -> Outcome.Passed("followed"),
    check("pwm-edges") -> Outcome.Failed("0 rising edges"),
    check("tsl2561")   -> Outcome.Skipped("not asked for")
  )

  test(
    "a line per check, with its label and its detail, and the names aligned"
  ) {
    val lines = Report.render(results).linesIterator.toList
    assertEquals(lines(0), "PASS  gpio       followed")
    assertEquals(lines(1), "FAIL  pwm-edges  0 rising edges")
    assertEquals(lines(2), "SKIP  tsl2561    not asked for")
  }

  test("the total counts each kind") {
    assertEquals(Report.summary(results), "1 passed, 1 failed, 1 skipped")
    assert(Report.render(results).endsWith("1 passed, 1 failed, 1 skipped"))
  }

  test("a failed check fails the run") {
    assert(Report.failed(results))
  }

  test("skipped checks alone do not fail the run") {
    assert(!Report.failed(results.filterNot(_._2.isInstanceOf[Outcome.Failed])))
  }

  test("nothing to report is not a failure") {
    assert(!Report.failed(Nil))
    assertEquals(Report.summary(Nil), "0 passed, 0 failed, 0 skipped")
  }
}

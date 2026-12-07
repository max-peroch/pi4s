package pi4s.smoketest

import cats.effect.IO
import cats.effect.testkit.TestControl
import munit.CatsEffectSuite
import pi4s.HardwareError
import scala.concurrent.duration.*

class RunnerSuite extends CatsEffectSuite {

  private def run(plan: Check.Plan): IO[Outcome] =
    TestControl.executeEmbed(
      Runner.execute(Check("c", "a check", plan), 5.seconds)
    )

  test("what a check finds is a pass") {
    run(Check.Plan.Run(IO.pure("found it")))
      .assertEquals(Outcome.Passed("found it"))
  }

  test("a result that is wrong is a failure, with its reason") {
    run(Check.Plan.Run(IO.raiseError(new CheckFailed("it was 3, not 4"))))
      .assertEquals(Outcome.Failed("it was 3, not 4"))
  }

  test("a call that did not work is a failure, with the reason of the kernel") {
    run(
      Check.Plan.Run(
        IO.raiseError(HardwareError.CallFailed("open", 13, "Permission denied"))
      )
    )
      .map(found =>
        assert(
          found.toString.contains("Permission denied") && found.toString
            .contains("13"),
          found
        )
      )
  }

  test("a check that never ends is a failure, after its timeout") {
    run(Check.Plan.Run(IO.never))
      .assertEquals(Outcome.Failed("nothing came of it in 5 seconds"))
  }

  test("any other error is a failure that names it") {
    run(Check.Plan.Run(IO.raiseError(new IllegalStateException("odd"))))
      .assertEquals(Outcome.Failed("IllegalStateException: odd"))
  }

  test("a skipped check is not run") {
    run(Check.Plan.Skip("not asked for"))
      .assertEquals(Outcome.Skipped("not asked for"))
  }
}

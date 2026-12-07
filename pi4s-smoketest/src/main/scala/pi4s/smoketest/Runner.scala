package pi4s.smoketest

import cats.effect.IO
import pi4s.HardwareError
import scala.concurrent.TimeoutException
import scala.concurrent.duration.FiniteDuration

object Runner {

  /** Runs a check for at most `timeout`: what it finds is a pass, what is wrong
    * with the board is a failure, and a call that did not work is a failure
    * with its reason.
    */
  def execute(check: Check, timeout: FiniteDuration): IO[Outcome] =
    check.plan match {
      case Check.Plan.Skip(reason) => IO.pure(Outcome.Skipped(reason))
      case Check.Plan.Run(action)  =>
        action.timeout(timeout).attempt.map {
          case Right(detail)             => Outcome.Passed(detail)
          case Left(failed: CheckFailed) => Outcome.Failed(failed.reason)
          case Left(_: TimeoutException) =>
            Outcome.Failed(s"nothing came of it in $timeout")
          case Left(error: HardwareError) => Outcome.Failed(error.getMessage)
          case Left(other)                =>
            Outcome.Failed(
              s"${other.getClass.getSimpleName}: ${other.getMessage}"
            )
        }
    }
}

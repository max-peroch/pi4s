package pi4s.smoketest

import cats.effect.IO

/** One thing to try on the board. `Plan.Run` ends with what it found, or fails:
  * with [[CheckFailed]] for a result that is wrong, with anything else for a
  * call that did not work.
  */
final case class Check(name: String, description: String, plan: Check.Plan)

object Check {

  enum Plan {
    case Run(action: IO[String])
    case Skip(reason: String)
  }
}

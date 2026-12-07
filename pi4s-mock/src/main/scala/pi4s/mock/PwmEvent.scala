package pi4s.mock

import pi4s.pwm.DutyCycle
import scala.concurrent.duration.FiniteDuration

/** What was asked of a [[MockPwm]], in the order it was asked. */
enum PwmEvent {
  case Set(period: FiniteDuration, dutyCycle: DutyCycle)
  case Stopped
}

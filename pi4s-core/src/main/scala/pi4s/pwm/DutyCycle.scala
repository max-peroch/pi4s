package pi4s.pwm

import cats.{Order, Show}

/** The fraction of the period that the line is high, 0.0 to 1.0. */
opaque type DutyCycle = Double

object DutyCycle {

  def apply(fraction: Double): Either[String, DutyCycle] =
    if (fraction >= 0.0 && fraction <= 1.0) Right(fraction)
    else Left(s"A duty cycle is between 0.0 and 1.0: $fraction")

  extension (dutyCycle: DutyCycle) def fraction: Double = dutyCycle

  given Order[DutyCycle] = Order.by[DutyCycle, Double](_.fraction)
  given Show[DutyCycle]  = dutyCycle => s"DutyCycle(${dutyCycle.fraction})"
}

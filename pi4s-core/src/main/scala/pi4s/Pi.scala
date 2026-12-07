package pi4s

import pi4s.gpio.Gpio
import pi4s.i2c.I2cAccess
import pi4s.pwm.PwmAccess
import pi4s.spi.SpiAccess

/** The hardware of a Raspberry Pi. Everything is a `Resource`: the line, bus or
  * channel is released when the scope ends, on error and on cancellation.
  */
trait Pi[F[_]]
    extends Gpio[F]
    with I2cAccess[F]
    with SpiAccess[F]
    with PwmAccess[F]

package pi4s.i2c

import cats.effect.Resource

/** The I2C buses. Each device is a `Resource`: the bus is released when the
  * scope ends, on error and on cancellation.
  */
trait I2cAccess[F[_]] {
  def i2c(bus: I2cBus, address: I2cAddress): Resource[F, I2C[F]]
}

package pi4s.i2c

import cats.{Order, Show}

/** The N of `/dev/i2c-N`. */
opaque type I2cBus = Int

object I2cBus {

  def apply(number: Int): Either[String, I2cBus] =
    if (number >= 0) Right(number)
    else Left(s"An I2C bus number is not negative: $number")

  extension (bus: I2cBus) def number: Int = bus

  given Order[I2cBus] = Order.by[I2cBus, Int](_.number)
  given Show[I2cBus]  = bus => s"I2cBus(${bus.number})"
}

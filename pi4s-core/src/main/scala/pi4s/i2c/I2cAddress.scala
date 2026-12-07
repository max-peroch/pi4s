package pi4s.i2c

import cats.{Order, Show}

/** A 7-bit device address, 0x00 to 0x7F. */
opaque type I2cAddress = Int

object I2cAddress {

  def apply(value: Int): Either[String, I2cAddress] =
    if (value >= 0 && value <= 0x7f) Right(value)
    else Left(s"An I2C address is 7 bits, 0x00 to 0x7F: $value")

  extension (address: I2cAddress) def value: Int = address

  given Order[I2cAddress] = Order.by[I2cAddress, Int](_.value)
  given Show[I2cAddress]  = address => f"I2cAddress(0x${address.value}%02x)"
}

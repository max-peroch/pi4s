package pi4s.gpio

import cats.{Order, Show}

/** A GPIO line, by its offset on the chip (the number the kernel's GPIO v2 uAPI
  * uses).
  */
opaque type Pin = Int

object Pin {

  def apply(offset: Int): Either[String, Pin] =
    if (offset >= 0) Right(offset)
    else Left(s"A pin offset is not negative: $offset")

  extension (pin: Pin) def offset: Int = pin

  given Order[Pin] = Order.by[Pin, Int](_.offset)
  given Show[Pin]  = pin => s"Pin(${pin.offset})"
}

package pi4s.spi

import cats.{Order, Show}

/** The X of `/dev/spidevX.Y`. */
opaque type SpiBus = Int

object SpiBus {

  def apply(number: Int): Either[String, SpiBus] =
    if (number >= 0) Right(number)
    else Left(s"An SPI bus number is not negative: $number")

  extension (bus: SpiBus) def number: Int = bus

  given Order[SpiBus] = Order.by[SpiBus, Int](_.number)
  given Show[SpiBus]  = bus => s"SpiBus(${bus.number})"
}

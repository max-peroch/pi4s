package pi4s.spi

import cats.{Order, Show}

/** The Y of `/dev/spidevX.Y`. */
opaque type ChipSelect = Int

object ChipSelect {

  def apply(number: Int): Either[String, ChipSelect] =
    if (number >= 0) Right(number)
    else Left(s"A chip select is not negative: $number")

  extension (chipSelect: ChipSelect) def number: Int = chipSelect

  given Order[ChipSelect] = Order.by[ChipSelect, Int](_.number)
  given Show[ChipSelect]  = chipSelect => s"ChipSelect(${chipSelect.number})"
}

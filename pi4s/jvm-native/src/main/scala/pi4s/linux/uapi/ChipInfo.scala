package pi4s.linux.uapi

/** `struct gpiochip_info`: the name of the chip's device, its label and its
  * number of lines.
  */
private[pi4s] final case class ChipInfo(name: String, label: String, lines: Int)

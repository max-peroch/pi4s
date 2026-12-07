package pi4s

/** Why an operation on the hardware failed. A `Throwable`, because it is what
  * `raiseError` takes.
  */
enum HardwareError(message: String) extends Exception(message) {

  /** A system call failed: `errno` is the code and `reason` its text, as
    * `strerror` gives it.
    */
  case CallFailed(call: String, errno: Int, reason: String)
      extends HardwareError(s"$call failed: $reason (errno $errno)")

  /** None of the GPIO chips found is one of the Raspberry Pi's. */
  case NoChip(labelsSeen: List[String])
      extends HardwareError(
        s"No GPIO chip of a Raspberry Pi found; chips seen: ${labelsSeen.mkString(", ")}"
      )

  /** An argument the hardware cannot take, such as a transfer that is too long.
    */
  case InvalidArgument(detail: String)
      extends HardwareError(s"Invalid argument: $detail")

  /** The kernel gave back something this library does not understand. */
  case Unexpected(detail: String)
      extends HardwareError(s"Unexpected answer from the kernel: $detail")
}

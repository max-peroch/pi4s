package pi4s.gpio

import cats.effect.IO
import fs2.Stream
import pi4s.linux.Kernel
import pi4s.linux.ffi.Syscalls
import pi4s.linux.uapi.GpioV2

/** An input line. The kernel queues its events on the line's descriptor, and
  * `edges` reads them. The queue is read by one consumer: a second subscriber
  * takes edges away from the first, and the kernel keeps edges from the request
  * of the line, not from the subscription.
  */
private[gpio] final class LineInput(
    val pin: Pin,
    line: Int,
    val edges: Stream[IO, Edge]
) extends DigitalInput[IO] {

  def read: IO[Level] =
    Kernel
      .call(
        "ioctl(GPIO_V2_LINE_GET_VALUES)",
        Syscalls.ioctl(line, GpioV2.GetValues, GpioV2.valuesRequest)
      )
      .map(GpioV2.levelFrom)
}

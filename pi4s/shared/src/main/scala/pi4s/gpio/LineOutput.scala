package pi4s.gpio

import cats.effect.IO
import pi4s.linux.Kernel
import pi4s.linux.ffi.Syscalls
import pi4s.linux.uapi.GpioV2

private[gpio] final class LineOutput(val pin: Pin, line: Int)
    extends DigitalOutput[IO] {

  def write(level: Level): IO[Unit] =
    Kernel
      .call(
        "ioctl(GPIO_V2_LINE_SET_VALUES)",
        Syscalls.ioctl(line, GpioV2.SetValues, GpioV2.valuesFrom(level))
      )
      .void

  def read: IO[Level] =
    Kernel
      .call(
        "ioctl(GPIO_V2_LINE_GET_VALUES)",
        Syscalls.ioctl(line, GpioV2.GetValues, GpioV2.valuesRequest)
      )
      .map(GpioV2.levelFrom)
}

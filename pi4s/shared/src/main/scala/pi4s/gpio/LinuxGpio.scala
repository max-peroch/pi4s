package pi4s.gpio

import cats.effect.{IO, Resource}
import cats.syntax.all.*
import pi4s.HardwareError
import pi4s.linux.Kernel
import pi4s.linux.ffi.{PlatformLineEvents, Syscalls}
import pi4s.linux.uapi.{ChipInfo, GpioV2, LineMode}

/** The GPIO lines of one chip, through the kernel's GPIO v2 character device:
  * with Scala Native's `extern` calls on Scala Native, and with FFM
  * (`java.lang.foreign`) on the JVM.
  *
  * It is `IO` and not generic in `F`, because on Scala Native the runtime's
  * file descriptor poller, which lets an input wait for an edge without
  * blocking a thread, is an `IO`.
  */
final class LinuxGpio private (chipPath: String) extends Gpio[IO] {

  def digitalOutput(pin: Pin, initial: Level): Resource[IO, DigitalOutput[IO]] =
    line(pin, LineMode.Output(initial)).map(new LineOutput(pin, _))

  def digitalInput(pin: Pin, bias: Bias): Resource[IO, DigitalInput[IO]] =
    for {
      fd <- line(pin, LineMode.Input(bias))
      // Prepared after the line, so unprepared before it is closed.
      edges <- PlatformLineEvents.edges(fd)
    } yield new LineInput(pin, fd, edges)

  /** The line's descriptor, closed when the scope ends. The chip's own
    * descriptor is only needed for the request: the line outlives it.
    */
  private def line(pin: Pin, mode: LineMode): Resource[IO, Int] =
    Resource.make(
      LinuxGpio
        .withChip(chipPath)(chip =>
          Kernel.call(
            "ioctl(GPIO_V2_GET_LINE)",
            Syscalls.ioctl(
              chip,
              GpioV2.GetLine,
              GpioV2.lineRequest(pin.offset, LinuxGpio.Consumer, mode)
            )
          )
        )
        .map(GpioV2.requestedFd)
    )(fd => Kernel.blocking("close", Syscalls.close(fd)))
}

object LinuxGpio {

  private val Consumer = "pi4s"

  // The chip of the 40-pin header, first: on a Pi 5 it is the RP1's, and the SoC's own
  // chip (also numbered low, on some kernels) does not carry the header.
  private val HeaderChipLabels =
    List("pinctrl-rp1", "pinctrl-bcm2711", "pinctrl-bcm2835")

  private val ChipsLooked = 16

  private val Enoent = 2

  def chip(path: String): Gpio[IO] = new LinuxGpio(path)

  /** The chip of the header, found by its label: the number of the chip varies
    * with the board and the kernel.
    */
  def detect: IO[Gpio[IO]] =
    (0 until ChipsLooked).toList
      .traverse(number =>
        chipInfo(s"/dev/gpiochip$number").map(_.map(number -> _))
      )
      .flatMap { found =>
        val chips = found.flatten
        HeaderChipLabels
          .collectFirstSome(label =>
            chips.collectFirst {
              case (number, info) if info.label == label => number
            }
          )
          .fold(
            IO.raiseError[Gpio[IO]](HardwareError.NoChip(chips.map(_._2.label)))
          )(number => IO.pure(chip(s"/dev/gpiochip$number")))
      }

  /** The chip's description, or `None` when it cannot be opened (there is no
    * such chip).
    */
  private def chipInfo(path: String): IO[Option[ChipInfo]] =
    withChip(path)(chip =>
      Kernel.call(
        "ioctl(GPIO_GET_CHIPINFO)",
        Syscalls.ioctl(
          chip,
          GpioV2.GetChipInfo,
          new Array[Byte](GpioV2.ChipInfoSize)
        )
      )
    ).map(bytes => Some(GpioV2.chipInfo(bytes)): Option[ChipInfo])
      .recover { case HardwareError.CallFailed("open", Enoent, _) => None }

  private def withChip[A](path: String)(use: Int => IO[A]): IO[A] =
    Resource
      .make(Kernel.blocking("open", Syscalls.open(path)))(fd =>
        Kernel.blocking("close", Syscalls.close(fd))
      )
      .use(use)
}

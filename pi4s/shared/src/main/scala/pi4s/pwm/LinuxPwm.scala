package pi4s.pwm

import cats.effect.{IO, Ref, Resource}
import cats.effect.std.Mutex
import cats.syntax.apply.*
import pi4s.HardwareError
import pi4s.linux.Kernel
import pi4s.linux.ffi.Syscalls

/** The PWM channels, through the kernel's sysfs interface (`/sys/class/pwm`):
  * plain file writes, so the same on the JVM and on Scala Native. The channel
  * needs an overlay that enables it (`dtoverlay=pwm`, or `pwm-2chan`) and a
  * user allowed to write the files.
  */
object LinuxPwm extends PwmAccess[IO] {

  private val Ebusy = 16

  def pwm(channel: PwmChannel): Resource[IO, Pwm[IO]] = {
    val chip      = s"/sys/class/pwm/pwmchip${channel.chip}"
    val directory = s"$chip/pwm${channel.channel}"
    Resource
      .make(exportChannel(chip, channel))(_ =>
        release(chip, directory, channel)
      )
      .evalMap(_ =>
        (Ref.of[IO, Option[Long]](None), Mutex[IO])
          .mapN(new LinuxPwmDevice(directory, _, _))
      )
  }

  /** A channel that is already exported (by an earlier run that did not
    * unexport it) is taken as it is.
    */
  private def exportChannel(chip: String, channel: PwmChannel): IO[Unit] =
    write(s"$chip/export", channel.channel.toString).recover {
      case HardwareError.CallFailed(_, Ebusy, _) => ()
    }

  /** Stops the channel, then unexports it. A channel that cannot be stopped is
    * still unexported.
    */
  private def release(
      chip: String,
      directory: String,
      channel: PwmChannel
  ): IO[Unit] =
    write(s"$directory/enable", "0").attempt >>
      write(s"$chip/unexport", channel.channel.toString)

  private def write(path: String, value: String): IO[Unit] =
    Kernel.blocking(s"write($path)", Syscalls.writeText(path, value))
}

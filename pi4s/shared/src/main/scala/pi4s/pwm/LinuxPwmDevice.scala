package pi4s.pwm

import cats.effect.{IO, Ref}
import cats.effect.std.Mutex
import cats.syntax.all.*
import pi4s.HardwareError
import pi4s.linux.Kernel
import pi4s.linux.ffi.Syscalls
import scala.concurrent.duration.*

/** One exported channel, `directory` being `/sys/class/pwm/pwmchipN/pwmM`.
  * `set` and `stop` take `lock`, so that two fibers cannot interleave their
  * writes: the order the files are written in is what the kernel accepts, and
  * `period` is what that order was worked out from.
  */
private[pwm] final class LinuxPwmDevice(
    directory: String,
    period: Ref[IO, Option[Long]],
    lock: Mutex[IO]
) extends Pwm[IO] {

  def set(newPeriod: FiniteDuration, dutyCycle: DutyCycle): IO[Unit] =
    lock.lock.surround(
      period.get.flatMap { previous =>
        IO.fromEither(
          PwmPlan(previous, newPeriod, dutyCycle).left
            .map(HardwareError.InvalidArgument(_))
        ).flatMap { writes =>
          // Just exported, the files may not yet belong to the user: udev has not caught up.
          val attempts =
            if (previous.isEmpty) LinuxPwmDevice.AttemptsAfterExport else 1
          writes
            .traverse_(write => writeFile(write.file, write.value, attempts)) >>
            period.set(Some(newPeriod.toNanos))
        }
      }
    )

  def stop: IO[Unit] = lock.lock.surround(writeFile("enable", "0", 1))

  private def writeFile(
      file: String,
      value: String,
      attempts: Int
  ): IO[Unit] = {
    val path = s"$directory/$file"
    LinuxPwmDevice.retrying(attempts)(
      Kernel.blocking(s"write($path)", Syscalls.writeText(path, value))
    )
  }
}

private[pwm] object LinuxPwmDevice {

  val AttemptsAfterExport: Int = 20

  private val RetryDelay = 50.millis
  private val Enoent     = 2
  private val Eacces     = 13

  /** `io`, made again while it fails because the file is not there or not yet
    * the user's.
    */
  def retrying[A](attempts: Int)(io: IO[A]): IO[A] =
    io.recoverWith {
      case HardwareError.CallFailed(_, errno, _)
          if attempts > 1 && (errno == Enoent || errno == Eacces) =>
        IO.sleep(RetryDelay) >> retrying(attempts - 1)(io)
    }
}

package pi4s.linux

import cats.effect.IO
import pi4s.HardwareError
import pi4s.gpio.Edge
import pi4s.linux.ffi.{Syscalls, SyscallFailure}
import pi4s.linux.uapi.GpioV2

/** The system calls, suspended into `IO`, with a failure raised as a
  * [[HardwareError]].
  */
private[pi4s] object Kernel {

  def call[A](name: String, result: => Either[SyscallFailure, A]): IO[A] =
    lift(name, IO.delay(result))

  /** For a call that waits: it runs on the blocking pool. */
  def blocking[A](name: String, result: => Either[SyscallFailure, A]): IO[A] =
    lift(name, IO.blocking(result))

  /** For a call that is already an `IO`, such as one made on a worker thread.
    */
  def suspended[A](
      name: String,
      result: IO[Either[SyscallFailure, A]]
  ): IO[A] =
    lift(name, result)

  /** The next event queued on the line, or `None` when there is none yet. */
  def nextEdge(line: Int): IO[Option[Edge]] =
    call("read(line event)", Syscalls.read(line, GpioV2.LineEventSize))
      .flatMap {
        case None        => IO.pure(None)
        case Some(bytes) =>
          IO.fromEither(
            GpioV2.event(bytes).left.map(HardwareError.Unexpected(_))
          ).map(Some(_))
      }

  private def lift[A](
      name: String,
      attempt: IO[Either[SyscallFailure, A]]
  ): IO[A] =
    attempt.flatMap {
      case Right(value)  => IO.pure(value)
      case Left(failure) =>
        IO.raiseError(
          HardwareError.CallFailed(name, failure.errno, failure.reason)
        )
    }
}

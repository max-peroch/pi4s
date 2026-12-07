package pi4s.linux.ffi

import pi4s.linux.uapi.{I2cDev, SpiDev}
import scala.annotation.tailrec
import scala.scalanative.libc.{errno, string}
import scala.scalanative.posix.{errno as errnoCodes, fcntl as fcntlFlags}
import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*
import scala.util.control.NonFatal

/** The system calls the GPIO backend makes, as plain blocking calls that run
  * when invoked: the impure edge, which [[pi4s.linux.Kernel]] suspends into
  * `IO`. A failure is the `errno` and its text, read right after the call on
  * the same thread.
  */
private[pi4s] object Syscalls {

  def open(path: String): Either[SyscallFailure, Int] =
    openWith(path, fcntlFlags.O_RDWR | fcntlFlags.O_CLOEXEC)

  private def openWith(path: String, flags: Int): Either[SyscallFailure, Int] =
    Zone.acquire { implicit zone =>
      checked(CLib.open(toCString(path), flags, 0))
    }

  /** `use` on a descriptor opened on `path`, which is closed afterwards
    * whatever comes of it: also when `use` throws, which goes on after the
    * close.
    */
  private def withOpened[A](path: String, flags: Int)(
      use: Int => Either[SyscallFailure, A]
  ): Either[SyscallFailure, A] =
    openWith(path, flags).flatMap { fd =>
      val used =
        try use(fd)
        catch {
          case NonFatal(error) =>
            close(fd)
            throw error
        }
      val closed = close(fd)
      used.flatMap(value => closed.map(_ => value))
    }

  /** Writes `text` to an existing file in one `write` call, as a sysfs
    * attribute needs.
    */
  def writeText(path: String, text: String): Either[SyscallFailure, Unit] =
    withOpened(path, fcntlFlags.O_WRONLY | fcntlFlags.O_CLOEXEC) { fd =>
      Zone.acquire { implicit zone =>
        val bytes  = text.getBytes(java.nio.charset.StandardCharsets.UTF_8)
        val memory = alloc[Byte](Math.max(bytes.length, 1))
        copyIn(bytes, memory)
        val count = CLib.write(fd, memory, bytes.length.toCSize).toLong
        if (count == bytes.length.toLong) Right(())
        else if (count >= 0L) Left(failure(errnoCodes.EIO))
        else Left(failure(errno.errno))
      }
    }

  def close(fd: Int): Either[SyscallFailure, Unit] =
    checked(CLib.close(fd)).map(_ => ())

  def setNonBlocking(fd: Int): Either[SyscallFailure, Unit] =
    for {
      flags <- checked(CLib.fcntl(fd, fcntlFlags.F_GETFL))
      _     <- checked(
        CLib.fcntl(fd, fcntlFlags.F_SETFL, flags | fcntlFlags.O_NONBLOCK)
      )
    } yield ()

  /** An ioctl on a struct: `argument` goes in, and the struct the kernel filled
    * comes back.
    */
  def ioctl(
      fd: Int,
      request: Long,
      argument: Array[Byte]
  ): Either[SyscallFailure, Array[Byte]] =
    Zone.acquire { implicit zone =>
      val memory = alloc[Byte](argument.length)
      copyIn(argument, memory)
      checked(CLib.ioctl(fd, request, memory)).map(_ =>
        copyOut(memory, argument.length)
      )
    }

  /** An `I2C_RDWR` transfer to the device at `address`: a write of `write` if
    * it is not empty, then, with a repeated start, a read of `readLength` bytes
    * if it is not zero, which are returned. The kernel returns the number of
    * messages it carried out.
    */
  def i2cTransfer(
      fd: Int,
      address: Int,
      write: Array[Byte],
      readLength: Int
  ): Either[SyscallFailure, Array[Byte]] =
    Zone.acquire { implicit zone =>
      val writes   = if (write.isEmpty) 0 else 1
      val reads    = if (readLength == 0) 0 else 1
      val count    = writes + reads
      val out      = alloc[Byte](Math.max(write.length, 1))
      val in       = alloc[Byte](Math.max(readLength, 1))
      val messages = alloc[Byte](I2cDev.MessageSize * count)
      val data     = alloc[Byte](I2cDev.DataSize)
      copyIn(write, out)
      def put(index: Int, message: Array[Byte], buffer: Ptr[Byte]): Unit = {
        val at = messages + (index * I2cDev.MessageSize)
        copyIn(message, at)
        !(at + I2cDev.MessageBufferOffset).asInstanceOf[Ptr[Ptr[Byte]]] = buffer
      }
      if (writes == 1)
        put(0, I2cDev.message(address, read = false, write.length), out)
      if (reads == 1)
        put(writes, I2cDev.message(address, read = true, readLength), in)
      copyIn(I2cDev.data(count), data)
      !(data + I2cDev.DataMessagesOffset).asInstanceOf[Ptr[Ptr[Byte]]] =
        messages
      checked(CLib.ioctl(fd, I2cDev.Rdwr, data)).flatMap { carriedOut =>
        if (carriedOut == count) Right(copyOut(in, readLength))
        else Left(failure(errnoCodes.EIO))
      }
    }

  /** A full-duplex `SPI_IOC_MESSAGE(1)`: `out` is clocked out and as many bytes
    * are clocked in, and returned. The kernel returns the number of bytes it
    * transferred.
    */
  def spiTransfer(
      fd: Int,
      out: Array[Byte]
  ): Either[SyscallFailure, Array[Byte]] =
    Zone.acquire { implicit zone =>
      val tx       = alloc[Byte](out.length)
      val rx       = alloc[Byte](out.length)
      val transfer = alloc[Byte](SpiDev.TransferSize)
      copyIn(out, tx)
      copyIn(SpiDev.transfer(tx.toLong, rx.toLong, out.length), transfer)
      checked(CLib.ioctl(fd, SpiDev.Message, transfer)).flatMap { count =>
        if (count == out.length) Right(copyOut(rx, out.length))
        else Left(failure(errnoCodes.EIO))
      }
    }

  /** One read of exactly `size` bytes, such as one event. `None` when nothing
    * is there yet (the descriptor is non-blocking); an interrupted call is made
    * again.
    */
  @tailrec
  def read(fd: Int, size: Int): Either[SyscallFailure, Option[Array[Byte]]] =
    Zone.acquire[Either[SyscallFailure, ReadOutcome]] { implicit zone =>
      val memory = alloc[Byte](size)
      val count  = CLib.read(fd, memory, size.toCSize).toLong
      if (count == size.toLong)
        Right(ReadOutcome.Data(copyOut(memory, size)))
      else if (count >= 0L) Left(failure(errnoCodes.EIO))
      else {
        val code = errno.errno
        if (code == errnoCodes.EAGAIN) Right(ReadOutcome.Empty)
        else if (code == errnoCodes.EINTR) Right(ReadOutcome.Interrupted)
        else Left(failure(code))
      }
    } match {
      case Right(ReadOutcome.Interrupted) => read(fd, size)
      case Right(ReadOutcome.Data(bytes)) => Right(Some(bytes))
      case Right(ReadOutcome.Empty)       => Right(None)
      case Left(problem)                  => Left(problem)
    }

  private def checked(result: CInt): Either[SyscallFailure, Int] =
    if (result >= 0) Right(result) else Left(failure(errno.errno))

  private def failure(code: Int): SyscallFailure =
    SyscallFailure(code, fromCString(string.strerror(code)))

  private def copyIn(bytes: Array[Byte], memory: Ptr[Byte]): Unit =
    if (bytes.length > 0) {
      string.memcpy(memory, bytes.at(0), bytes.length.toCSize)
      ()
    }

  private def copyOut(memory: Ptr[Byte], size: Int): Array[Byte] = {
    val bytes = new Array[Byte](size)
    if (size > 0) string.memcpy(bytes.at(0), memory, size.toCSize)
    bytes
  }
}

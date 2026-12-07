package pi4s.linux.ffi

import cats.effect.IO
import pi4s.linux.uapi.{I2cDev, SpiDev}
import scala.annotation.tailrec
import scala.scalajs.js
import scala.scalajs.js.typedarray.*
import scala.util.control.NonFatal

/** The system calls the backends make, through koffi on Node.js: plain calls
  * that run when invoked, the impure edge, which [[pi4s.linux.Kernel]] suspends
  * into `IO`. A failure is the `errno` and its text, read right after the call
  * on the same thread.
  *
  * A call on the main thread holds Node's event loop for as long as the call
  * takes: an `ioctl` on a bus is a few milliseconds. Waiting for an edge is
  * `pollAsync`, on a worker thread. A variadic function (`open`, `fcntl`,
  * `ioctl`) cannot be called asynchronously.
  */
private[pi4s] object Syscalls {

  private val platform = js.Dynamic.global.process.platform.asInstanceOf[String]

  // The flags that differ between Linux (every Raspberry Pi) and macOS, where the library is
  // only developed. The errno codes are koffi's, for the platform it runs on.
  private val linux = platform == "linux"

  private val oRdwr: Int     = 0x2
  private val oWronly: Int   = 0x1
  private val oCloexec: Int  = if (linux) 0x80000 else 0x1000000
  private val oNonblock: Int = if (linux) 0x800 else 0x4
  private val fGetfl: Int    = 3
  private val fSetfl: Int    = 4
  private val pollin: Int    = 0x1

  private def errnoCode(name: String): Int =
    Koffi.os.errno.selectDynamic(name).asInstanceOf[Int]

  private val eagain: Int = errnoCode("EAGAIN")
  private val eintr: Int  = errnoCode("EINTR")
  private val eio: Int    = errnoCode("EIO")

  private val libc: Library =
    Koffi.load(if (platform == "darwin") "libSystem.B.dylib" else "libc.so.6")

  private val openFn: NativeFunction =
    libc.func("int open(const char *path, int flags, ...)")
  private val closeFn: NativeFunction = libc.func("int close(int fd)")
  private val readFn: NativeFunction  =
    libc.func("long read(int fd, void *buffer, unsigned long count)")
  private val writeFn: NativeFunction =
    libc.func("long write(int fd, const void *buffer, unsigned long count)")
  private val fcntlFn: NativeFunction =
    libc.func("int fcntl(int fd, int command, ...)")
  private val ioctlFn: NativeFunction =
    libc.func("int ioctl(int fd, unsigned long request, ...)")
  private val pollFn: NativeFunction =
    libc.func("int poll(void *fds, unsigned long count, int timeout)")
  private val strerrorFn: NativeFunction =
    libc.func("const char *strerror(int code)")

  def open(path: String): Either[SyscallFailure, Int] =
    openWith(path, oRdwr | oCloexec)

  private def openWith(path: String, flags: Int): Either[SyscallFailure, Int] =
    checked(callInt(openFn, path, flags, "int", 0))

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
    withOpened(path, oWronly | oCloexec) { fd =>
      val bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8)
      val count = callDouble(
        writeFn,
        fd,
        Block.toUint8Array(bytes),
        bytes.length.toDouble
      ).toLong
      if (count == bytes.length.toLong) Right(())
      else if (count >= 0L) Left(failure(eio))
      else Left(failure(Koffi.errno()))
    }

  def close(fd: Int): Either[SyscallFailure, Unit] =
    checked(callInt(closeFn, fd)).map(_ => ())

  def setNonBlocking(fd: Int): Either[SyscallFailure, Unit] =
    for {
      flags <- checked(callInt(fcntlFn, fd, fGetfl))
      _     <- checked(callInt(fcntlFn, fd, fSetfl, "int", flags | oNonblock))
    } yield ()

  /** An ioctl on a struct: `argument` goes in, and the struct the kernel filled
    * comes back.
    */
  def ioctl(
      fd: Int,
      request: Long,
      argument: Array[Byte]
  ): Either[SyscallFailure, Array[Byte]] = {
    val memory = Block.toUint8Array(argument)
    checked(callInt(ioctlFn, fd, request.toDouble, "void *", memory)).map(_ =>
      Block.toBytes(memory)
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
  ): Either[SyscallFailure, Array[Byte]] = {
    val writes   = if (write.isEmpty) 0 else 1
    val reads    = if (readLength == 0) 0 else 1
    val count    = writes + reads
    val out      = new Block(write.length)
    val in       = new Block(readLength)
    val messages = new Block(I2cDev.MessageSize * count)
    val encoded  = new Array[Byte](I2cDev.MessageSize * count)
    out.write(write)
    def put(index: Int, message: Array[Byte], buffer: Block): Unit = {
      val offset = index * I2cDev.MessageSize
      message.copyToArray(encoded, offset)
      Block.putAddress(
        encoded,
        offset + I2cDev.MessageBufferOffset,
        buffer.address
      )
    }
    if (writes == 1)
      put(0, I2cDev.message(address, read = false, write.length), out)
    if (reads == 1)
      put(writes, I2cDev.message(address, read = true, readLength), in)
    messages.write(encoded)
    val data = I2cDev.data(count)
    Block.putAddress(data, I2cDev.DataMessagesOffset, messages.address)
    val outcome = checked(
      callInt(
        ioctlFn,
        fd,
        I2cDev.Rdwr.toDouble,
        "void *",
        Block.toUint8Array(data)
      )
    ).flatMap { carriedOut =>
      if (carriedOut == count) Right(in.read(readLength))
      else Left(failure(eio))
    }
    Block.keepAlive(out, in, messages)
    outcome
  }

  /** A full-duplex `SPI_IOC_MESSAGE(1)`: `out` is clocked out and as many bytes
    * are clocked in, and returned. The kernel returns the number of bytes it
    * transferred.
    */
  def spiTransfer(
      fd: Int,
      out: Array[Byte]
  ): Either[SyscallFailure, Array[Byte]] = {
    val tx = new Block(out.length)
    val rx = new Block(out.length)
    tx.write(out)
    val transfer = SpiDev.transfer(tx.address, rx.address, out.length)
    val outcome  = checked(
      callInt(
        ioctlFn,
        fd,
        SpiDev.Message.toDouble,
        "void *",
        Block.toUint8Array(transfer)
      )
    ).flatMap { count =>
      if (count == out.length) Right(rx.read(out.length))
      else Left(failure(eio))
    }
    Block.keepAlive(tx, rx)
    outcome
  }

  /** One read of exactly `size` bytes, such as one event. `None` when nothing
    * is there yet (the descriptor is non-blocking); an interrupted call is made
    * again.
    */
  @tailrec
  def read(fd: Int, size: Int): Either[SyscallFailure, Option[Array[Byte]]] = {
    val memory = new Uint8Array(size)
    val count  = callDouble(readFn, fd, memory, size.toDouble).toLong
    val outcome: Either[SyscallFailure, ReadOutcome] =
      if (count == size.toLong) Right(ReadOutcome.Data(Block.toBytes(memory)))
      else if (count >= 0L) Left(failure(eio))
      else {
        val code = Koffi.errno()
        if (code == eagain) Right(ReadOutcome.Empty)
        else if (code == eintr) Right(ReadOutcome.Interrupted)
        else Left(failure(code))
      }
    outcome match {
      case Right(ReadOutcome.Interrupted) => read(fd, size)
      case Right(ReadOutcome.Data(bytes)) => Right(Some(bytes))
      case Right(ReadOutcome.Empty)       => Right(None)
      case Left(problem)                  => Left(problem)
    }
  }

  /** Waits up to `timeoutMillis` for an event to be readable on `fd`: `true`
    * when there is one, `false` when the time ran out. The wait is on a worker
    * thread, so Node's event loop goes on; `errno` is not the caller's after
    * such a call, so a failure has none.
    */
  def pollAsync(
      fd: Int,
      timeoutMillis: Int
  ): IO[Either[SyscallFailure, Boolean]] =
    IO.async_ { complete =>
      // struct pollfd { int fd; short events; short revents; }
      val pollfd = new Uint8Array(8)
      val view   = new DataView(pollfd.buffer)
      view.setInt32(0, fd, true)
      view.setInt16(4, pollin.toShort, true)
      val finished: js.Function2[js.Any, js.Any, Unit] =
        (error: js.Any, result: js.Any) =>
          if (error != null && !js.isUndefined(error))
            complete(Left(js.JavaScriptException(error)))
          else {
            val ready = result.asInstanceOf[Int]
            complete(
              Right(
                if (ready > 0) Right(true)
                else if (ready == 0) Right(false)
                else Left(SyscallFailure(0, "poll failed"))
              )
            )
          }
      pollFn.callAsync(pollfd, 1, timeoutMillis, finished)
    }

  private def call(fn: NativeFunction, arguments: js.Any*): js.Any =
    fn(arguments*)

  private def callInt(fn: NativeFunction, arguments: js.Any*): Int =
    call(fn, arguments*).asInstanceOf[Int]

  private def callDouble(fn: NativeFunction, arguments: js.Any*): Double =
    call(fn, arguments*).asInstanceOf[Double]

  private def checked(result: Int): Either[SyscallFailure, Int] =
    if (result >= 0) Right(result) else Left(failure(Koffi.errno()))

  private def failure(code: Int): SyscallFailure =
    SyscallFailure(code, call(strerrorFn, code).asInstanceOf[String])
}

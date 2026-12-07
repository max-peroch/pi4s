package pi4s.linux.ffi

import java.lang.foreign.{
  Arena,
  FunctionDescriptor,
  Linker,
  MemoryLayout,
  MemorySegment
}
import java.lang.foreign.ValueLayout.{
  ADDRESS,
  JAVA_BYTE,
  JAVA_INT,
  JAVA_LONG,
  JAVA_SHORT
}
import java.lang.invoke.MethodHandle
import pi4s.linux.uapi.{I2cDev, SpiDev}
import scala.annotation.tailrec
import scala.util.control.NonFatal

/** The system calls the GPIO backend makes, through the Foreign Function &
  * Memory API (final in JDK 22): plain blocking calls that run when invoked,
  * the impure edge, which [[pi4s.linux.Kernel]] suspends into `IO`. A failure
  * is the `errno` and its text: the linker captures `errno` right after the
  * call, on the same thread.
  *
  * Native access must be granted (`--enable-native-access`).
  */
private[pi4s] object Syscalls {

  // The flags and codes that differ between Linux (every Raspberry Pi) and macOS, where the
  // library is only developed.
  private val linux = System.getProperty("os.name").startsWith("Linux")

  private val oRdwr: Int     = 0x2
  private val oWronly: Int   = 0x1
  private val oCloexec: Int  = if (linux) 0x80000 else 0x1000000
  private val oNonblock: Int = if (linux) 0x800 else 0x4
  private val fGetfl: Int    = 3
  private val fSetfl: Int    = 4
  private val pollin: Short  = 0x1
  private val eagain: Int    = if (linux) 11 else 35
  private val eintr: Int     = 4
  private val eio: Int       = 5

  private val linker = Linker.nativeLinker()
  private val libc   = linker.defaultLookup()

  private val captureLayout = Linker.Option.captureStateLayout()
  private val captureErrno  = Linker.Option.captureCallState("errno")
  private val errnoOffset   =
    captureLayout.byteOffset(MemoryLayout.PathElement.groupElement("errno"))

  // `open`, `fcntl` and `ioctl` are variadic in C: on Apple Silicon a variadic argument is
  // passed differently from a fixed one, so the first variadic argument is declared.
  private val variadicFrom = Linker.Option.firstVariadicArg(2)

  /** A symbol missing from the C library fails here, naming it, rather than as
    * a `NoSuchElementException` from the initialisation of this object.
    */
  private def downcall(
      name: String,
      descriptor: FunctionDescriptor,
      options: Linker.Option*
  ): MethodHandle =
    linker.downcallHandle(
      libc
        .find(name)
        .orElseThrow(() =>
          new UnsatisfiedLinkError(s"The C library has no `$name`")
        ),
      descriptor,
      options*
    )

  private val openHandle: MethodHandle = downcall(
    "open",
    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_INT),
    captureErrno,
    variadicFrom
  )
  private val closeHandle: MethodHandle =
    downcall("close", FunctionDescriptor.of(JAVA_INT, JAVA_INT), captureErrno)
  private val readHandle: MethodHandle = downcall(
    "read",
    FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG),
    captureErrno
  )
  private val writeHandle: MethodHandle = downcall(
    "write",
    FunctionDescriptor.of(JAVA_LONG, JAVA_INT, ADDRESS, JAVA_LONG),
    captureErrno
  )
  private val fcntlHandle: MethodHandle = downcall(
    "fcntl",
    FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT, JAVA_INT),
    captureErrno,
    variadicFrom
  )
  private val ioctlHandle: MethodHandle = downcall(
    "ioctl",
    FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_LONG, ADDRESS),
    captureErrno,
    variadicFrom
  )
  private val pollHandle: MethodHandle = downcall(
    "poll",
    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, JAVA_INT),
    captureErrno
  )
  private val strerrorHandle: MethodHandle =
    downcall("strerror", FunctionDescriptor.of(ADDRESS, JAVA_INT))

  def open(path: String): Either[SyscallFailure, Int] =
    openWith(path, oRdwr | oCloexec)

  private def openWith(path: String, flags: Int): Either[SyscallFailure, Int] =
    confined { (arena, state) =>
      checked(
        state,
        callInt(
          openHandle,
          state,
          arena.allocateFrom(path),
          Int.box(flags),
          Int.box(0)
        )
      )
    }

  /** `use` on a descriptor opened on `path`, which is closed afterwards
    * whatever comes of it: also when `use` throws, which the FFI does for a
    * programming error, and which goes on after the close.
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
      confined { (arena, state) =>
        val bytes  = text.getBytes(java.nio.charset.StandardCharsets.UTF_8)
        val memory = arena.allocate(Math.max(bytes.length, 1).toLong)
        MemorySegment.copy(bytes, 0, memory, JAVA_BYTE, 0L, bytes.length)
        val count = callLong(
          writeHandle,
          state,
          Int.box(fd),
          memory,
          Long.box(bytes.length.toLong)
        )
        if (count == bytes.length.toLong) Right(())
        else if (count >= 0L) Left(failure(eio))
        else Left(failure(errno(state)))
      }
    }

  def close(fd: Int): Either[SyscallFailure, Unit] =
    confined((_, state) =>
      checked(state, callInt(closeHandle, state, Int.box(fd))).map(_ => ())
    )

  def setNonBlocking(fd: Int): Either[SyscallFailure, Unit] =
    confined { (_, state) =>
      for {
        flags <- checked(
          state,
          callInt(fcntlHandle, state, Int.box(fd), Int.box(fGetfl), Int.box(0))
        )
        _ <- checked(
          state,
          callInt(
            fcntlHandle,
            state,
            Int.box(fd),
            Int.box(fSetfl),
            Int.box(flags | oNonblock)
          )
        )
      } yield ()
    }

  /** An ioctl on a struct: `argument` goes in, and the struct the kernel filled
    * comes back.
    */
  def ioctl(
      fd: Int,
      request: Long,
      argument: Array[Byte]
  ): Either[SyscallFailure, Array[Byte]] =
    confined { (arena, state) =>
      val memory = arena.allocate(argument.length.toLong)
      MemorySegment.copy(argument, 0, memory, JAVA_BYTE, 0L, argument.length)
      checked(
        state,
        callInt(ioctlHandle, state, Int.box(fd), Long.box(request), memory)
      ).map(_ => memory.toArray(JAVA_BYTE))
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
    confined { (arena, state) =>
      val writes   = if (write.isEmpty) 0 else 1
      val reads    = if (readLength == 0) 0 else 1
      val count    = writes + reads
      val out      = arena.allocate(Math.max(write.length, 1).toLong)
      val in       = arena.allocate(Math.max(readLength, 1).toLong)
      val messages = arena.allocate((I2cDev.MessageSize * count).toLong)
      val data     = arena.allocate(I2cDev.DataSize.toLong)
      MemorySegment.copy(write, 0, out, JAVA_BYTE, 0L, write.length)
      def put(index: Int, message: Array[Byte], buffer: MemorySegment): Unit = {
        val offset = (index * I2cDev.MessageSize).toLong
        MemorySegment.copy(
          message,
          0,
          messages,
          JAVA_BYTE,
          offset,
          message.length
        )
        messages.set(ADDRESS, offset + I2cDev.MessageBufferOffset, buffer)
      }
      if (writes == 1)
        put(0, I2cDev.message(address, read = false, write.length), out)
      if (reads == 1)
        put(writes, I2cDev.message(address, read = true, readLength), in)
      MemorySegment.copy(
        I2cDev.data(count),
        0,
        data,
        JAVA_BYTE,
        0L,
        I2cDev.DataSize
      )
      data.set(ADDRESS, I2cDev.DataMessagesOffset.toLong, messages)
      checked(
        state,
        callInt(ioctlHandle, state, Int.box(fd), Long.box(I2cDev.Rdwr), data)
      ).flatMap { carriedOut =>
        if (carriedOut == count)
          Right(in.asSlice(0L, readLength.toLong).toArray(JAVA_BYTE))
        else Left(failure(eio))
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
    confined { (arena, state) =>
      val tx       = arena.allocate(out.length.toLong)
      val rx       = arena.allocate(out.length.toLong)
      val transfer = arena.allocate(SpiDev.TransferSize.toLong)
      MemorySegment.copy(out, 0, tx, JAVA_BYTE, 0L, out.length)
      val message = SpiDev.transfer(tx.address(), rx.address(), out.length)
      MemorySegment.copy(message, 0, transfer, JAVA_BYTE, 0L, message.length)
      checked(
        state,
        callInt(
          ioctlHandle,
          state,
          Int.box(fd),
          Long.box(SpiDev.Message),
          transfer
        )
      ).flatMap { count =>
        if (count == out.length) Right(rx.toArray(JAVA_BYTE))
        else Left(failure(eio))
      }
    }

  /** One read of exactly `size` bytes, such as one event. `None` when nothing
    * is there yet (the descriptor is non-blocking); an interrupted call is made
    * again.
    */
  @tailrec
  def read(fd: Int, size: Int): Either[SyscallFailure, Option[Array[Byte]]] =
    confined[ReadOutcome] { (arena, state) =>
      val memory = arena.allocate(size.toLong)
      val count  =
        callLong(readHandle, state, Int.box(fd), memory, Long.box(size.toLong))
      if (count == size.toLong)
        Right(ReadOutcome.Data(memory.toArray(JAVA_BYTE)))
      else if (count >= 0L) Left(failure(eio))
      else {
        val code = errno(state)
        if (code == eagain) Right(ReadOutcome.Empty)
        else if (code == eintr) Right(ReadOutcome.Interrupted)
        else Left(failure(code))
      }
    } match {
      case Right(ReadOutcome.Interrupted) => read(fd, size)
      case Right(ReadOutcome.Data(bytes)) => Right(Some(bytes))
      case Right(ReadOutcome.Empty)       => Right(None)
      case Left(problem)                  => Left(problem)
    }

  /** Waits up to `timeoutMillis` for an event to be readable on `fd`: `true`
    * when there is one, `false` when the time ran out or the wait was
    * interrupted.
    */
  def poll(fd: Int, timeoutMillis: Int): Either[SyscallFailure, Boolean] =
    confined { (arena, state) =>
      // struct pollfd { int fd; short events; short revents; }
      val pollfd = arena.allocate(8L)
      pollfd.set(JAVA_INT, 0L, fd)
      pollfd.set(JAVA_SHORT, 4L, pollin)
      val result =
        callInt(pollHandle, state, pollfd, Long.box(1L), Int.box(timeoutMillis))
      if (result > 0) Right(true)
      else if (result == 0 || errno(state) == eintr) Right(false)
      else Left(failure(errno(state)))
    }

  private def confined[A](
      use: (Arena, MemorySegment) => Either[SyscallFailure, A]
  ): Either[SyscallFailure, A] = {
    val arena = Arena.ofConfined()
    try use(arena, arena.allocate(captureLayout))
    finally arena.close()
  }

  /** The call, with the segment `errno` is captured into first, as the linker
    * asks. The result's type is the one the handle's descriptor says, so each
    * of the three below names it, in this one place.
    */
  private def invoke(
      handle: MethodHandle,
      state: MemorySegment,
      arguments: AnyRef*
  ): AnyRef =
    handle.invokeWithArguments((state +: arguments)*)

  private def callInt(
      handle: MethodHandle,
      state: MemorySegment,
      arguments: AnyRef*
  ): Int =
    invoke(handle, state, arguments*) match {
      case value: java.lang.Integer => value.intValue
    }

  private def callLong(
      handle: MethodHandle,
      state: MemorySegment,
      arguments: AnyRef*
  ): Long =
    invoke(handle, state, arguments*) match {
      case value: java.lang.Long => value.longValue
    }

  private def errno(state: MemorySegment): Int =
    state.get(JAVA_INT, errnoOffset)

  private def checked(
      state: MemorySegment,
      result: Int
  ): Either[SyscallFailure, Int] =
    if (result >= 0) Right(result) else Left(failure(errno(state)))

  private def failure(code: Int): SyscallFailure =
    strerrorHandle.invokeWithArguments(Int.box(code)) match {
      case text: MemorySegment =>
        SyscallFailure(code, text.reinterpret(Long.MaxValue).getString(0L))
    }
}

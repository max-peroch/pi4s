package pi4s.linux.ffi

import scala.scalanative.unsafe.*

/** The C library calls the GPIO backend makes, declared for Scala Native.
  *
  * `open`, `fcntl` and `ioctl` are variadic in C and are declared so: on Apple
  * Silicon a variadic argument is passed differently from a fixed one. A call
  * that can wait is `@blocking`, because Scala Native's garbage collector waits
  * for every thread to reach a safepoint, and a thread inside a call it was not
  * told about never does.
  *
  * Only 64-bit targets are supported, where C's `unsigned long` of an ioctl
  * request is 8 bytes.
  */
@extern
private[ffi] object CLib {

  @blocking
  def open(path: CString, flags: CInt, mode: Any*): CInt = extern

  @blocking
  def close(fd: CInt): CInt = extern

  @blocking
  def read(fd: CInt, buffer: Ptr[Byte], count: CSize): CSSize = extern

  @blocking
  def write(fd: CInt, buffer: Ptr[Byte], count: CSize): CSSize = extern

  def fcntl(fd: CInt, command: CInt, argument: Any*): CInt = extern

  @blocking
  def ioctl(fd: CInt, request: Long, argument: Any*): CInt = extern
}

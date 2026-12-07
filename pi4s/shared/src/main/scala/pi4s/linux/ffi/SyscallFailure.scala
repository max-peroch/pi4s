package pi4s.linux.ffi

/** A failed system call: the code `errno` held and its text, as `strerror`
  * gives it.
  */
private[pi4s] final case class SyscallFailure(errno: Int, reason: String)

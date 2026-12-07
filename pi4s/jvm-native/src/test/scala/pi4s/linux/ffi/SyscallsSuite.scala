package pi4s.linux.ffi

import munit.FunSuite

/** The calls the backends are built on, against files that exist on Linux and
  * macOS.
  */
class SyscallsSuite extends FunSuite {

  private val eio    = 5
  private val enoent = 2

  private def opened[A](path: String)(use: Int => A): A = {
    val fd = Syscalls.open(path).fold(failure => fail(failure.reason), identity)
    try use(fd)
    finally Syscalls.close(fd)
  }

  test("a read that returns what was asked for is the data") {
    opened("/dev/zero") { fd =>
      assertEquals(
        Syscalls.read(fd, 48).map(_.map(_.toList)),
        Right(Some(List.fill(48)(0.toByte)))
      )
    }
  }

  test("a read that returns less than was asked for is an I/O error") {
    opened("/dev/null") { fd =>
      assertEquals(Syscalls.read(fd, 48).left.map(_.errno), Left(eio))
    }
  }

  test("a file that does not exist fails with ENOENT") {
    assertEquals(
      Syscalls.open("/dev/pi4s-no-such-file").left.map(_.errno),
      Left(enoent)
    )
  }

  test("a failure carries the text of its errno") {
    assert(
      Syscalls.open("/dev/pi4s-no-such-file").left.exists(_.reason.nonEmpty)
    )
  }

  test("text is written to a file in one call") {
    assertEquals(Syscalls.writeText("/dev/null", "20000000"), Right(()))
  }

  test(
    "text written to a file that does not exist fails with ENOENT, with nothing to close"
  ) {
    assertEquals(
      Syscalls.writeText("/dev/pi4s-no-such-file", "1").left.map(_.errno),
      Left(enoent)
    )
  }
}

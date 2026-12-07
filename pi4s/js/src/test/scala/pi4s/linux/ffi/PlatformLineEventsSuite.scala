package pi4s.linux.ffi

import cats.effect.IO
import munit.CatsEffectSuite
import pi4s.gpio.Edge
import scala.concurrent.duration.*
import scala.scalajs.js
import scala.scalajs.js.typedarray.*

/** The wait for an edge, on a pipe: what the kernel queues on a line's
  * descriptor is a 48-byte event, and so is what is written here, so everything
  * from the `poll` to the decoded edge is the real code.
  */
class PlatformLineEventsSuite extends CatsEffectSuite {

  private val koffi = js.Dynamic.global.require("koffi")

  private val libc = koffi.load(
    if (js.Dynamic.global.process.platform.asInstanceOf[String] == "darwin")
      "libSystem.B.dylib"
    else "libc.so.6"
  )

  private val pipeFn  = libc.func("int pipe(int *fds)")
  private val writeFn =
    libc.func("long write(int fd, const void *buffer, unsigned long count)")

  private def newPipe(): (Int, Int) = {
    val fds = new Int32Array(2)
    pipeFn(fds)
    (fds(0), fds(1))
  }

  private def push(fd: Int, id: Int): Unit = {
    // struct gpio_v2_line_event: the id is at offset 8
    val event = new Uint8Array(48)
    new DataView(event.buffer).setInt32(8, id, true)
    writeFn(fd, event, 48.0)
    ()
  }

  private val rising  = 1
  private val falling = 2

  private def withPipe[A](use: (Int, Int) => IO[A]): IO[A] =
    IO.delay(newPipe()).flatMap { case (readEnd, writeEnd) =>
      use(readEnd, writeEnd).guarantee(
        IO.delay {
          Syscalls.close(readEnd)
          Syscalls.close(writeEnd)
          ()
        }
      )
    }

  test("poll says there is nothing to read, after its timeout") {
    withPipe((readEnd, _) =>
      for {
        started <- IO.monotonic
        ready   <- Syscalls.pollAsync(readEnd, 60)
        elapsed <- IO.monotonic.map(_ - started)
      } yield {
        assertEquals(ready, Right(false))
        assert(elapsed >= 50.millis, s"returned after $elapsed")
      }
    )
  }

  test("poll says there is something to read, at once") {
    withPipe((readEnd, writeEnd) =>
      IO.delay(push(writeEnd, rising)) >> Syscalls
        .pollAsync(readEnd, 1000)
        .map(ready => assertEquals(ready, Right(true)))
    )
  }

  test("a wait does not block Node's event loop") {
    withPipe((readEnd, _) =>
      for {
        started <- IO.monotonic
        waiting <- Syscalls.pollAsync(readEnd, 400).start
        _       <- IO.sleep(40.millis)
        elapsed <- IO.monotonic.map(_ - started)
        _       <- waiting.joinWithNever
      } yield assert(elapsed < 300.millis, s"the loop was held for $elapsed")
    )
  }

  test("the edges queued on the descriptor are read in order") {
    withPipe((readEnd, writeEnd) =>
      IO.delay {
        push(writeEnd, rising); push(writeEnd, falling); push(writeEnd, rising)
      } >>
        PlatformLineEvents
          .edges(readEnd)
          .use(_.take(3).compile.toList)
          .map(edges =>
            assertEquals(edges, List(Edge.Rising, Edge.Falling, Edge.Rising))
          )
    )
  }

  test("an edge that arrives while the stream waits reaches it") {
    withPipe((readEnd, writeEnd) =>
      PlatformLineEvents
        .edges(readEnd)
        .use(stream =>
          for {
            waiting <- stream.head.compile.lastOrError.start
            _       <- IO.sleep(150.millis)
            _       <- IO.delay(push(writeEnd, falling))
            edge    <- waiting.joinWithNever
          } yield assertEquals(edge, Edge.Falling)
        )
    )
  }

  test(
    "an event the library does not know fails the stream, rather than being skipped"
  ) {
    withPipe((readEnd, writeEnd) =>
      IO.delay(push(writeEnd, 9)) >>
        PlatformLineEvents
          .edges(readEnd)
          .use(_.take(1).compile.toList)
          .attempt
          .map(outcome =>
            assert(
              outcome.left
                .exists(_.isInstanceOf[pi4s.HardwareError.Unexpected]),
              outcome
            )
          )
    )
  }
}

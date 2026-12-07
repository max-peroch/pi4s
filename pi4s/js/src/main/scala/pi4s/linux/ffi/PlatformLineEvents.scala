package pi4s.linux.ffi

import cats.effect.{IO, Resource}
import cats.syntax.functor.*
import fs2.Stream
import pi4s.gpio.Edge
import pi4s.linux.Kernel

/** On Node.js the edges are waited for with `poll` on a worker thread,
  * `PollMillis` at a time, so that Node's event loop goes on: a stream that is
  * cancelled stops within that time, between two polls.
  */
private[pi4s] object PlatformLineEvents extends LineEvents {

  private val PollMillis = 100

  def edges(line: Int): Resource[IO, Stream[IO, Edge]] =
    // Non-blocking, so that a read that finds no event (another consumer took it) returns.
    Resource
      .eval(Kernel.call("fcntl(O_NONBLOCK)", Syscalls.setNonBlocking(line)))
      .as(Stream.repeatEval(next(line)).unNone)

  private def next(line: Int): IO[Option[Edge]] =
    Kernel
      .suspended("poll", Syscalls.pollAsync(line, PollMillis))
      .flatMap(ready => if (ready) Kernel.nextEdge(line) else IO.pure(None))
}

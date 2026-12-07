package pi4s.linux.ffi

import cats.effect.{IO, Resource}
import cats.syntax.functor.*
import fs2.Stream
import pi4s.gpio.Edge
import pi4s.linux.Kernel

/** On the JVM there is no poller to register the line's descriptor with, so the
  * edges are waited for with `poll` on the blocking pool, `PollMillis` at a
  * time: a stream that is cancelled stops within that time, between two polls.
  */
private[pi4s] object PlatformLineEvents extends LineEvents {

  private val PollMillis = 100

  def edges(line: Int): Resource[IO, Stream[IO, Edge]] =
    // Non-blocking, so that a read that finds no event (another consumer took it) returns.
    Resource
      .eval(Kernel.call("fcntl(O_NONBLOCK)", Syscalls.setNonBlocking(line)))
      .as(
        Stream.repeatEval(next(line)).unNone
      )

  private def next(line: Int): IO[Option[Edge]] =
    Kernel
      .blocking("poll", Syscalls.poll(line, PollMillis))
      .flatMap(ready => if (ready) Kernel.nextEdge(line) else IO.pure(None))
}

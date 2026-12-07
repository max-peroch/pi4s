package pi4s.linux.ffi

import cats.effect.{FileDescriptorPoller, IO, Resource}
import fs2.Stream
import pi4s.gpio.Edge
import pi4s.linux.Kernel

/** On Scala Native, the line's descriptor is non-blocking and registered with
  * the runtime's poller: waiting for an edge suspends the fiber and blocks no
  * thread.
  */
private[pi4s] object PlatformLineEvents extends LineEvents {

  def edges(line: Int): Resource[IO, Stream[IO, Edge]] =
    for {
      _ <- Resource.eval(
        Kernel.call("fcntl(O_NONBLOCK)", Syscalls.setNonBlocking(line))
      )
      poller <- Resource.eval(FileDescriptorPoller.get)
      handle <- poller.registerFileDescriptor(line, true, false)
    } yield Stream.repeatEval(
      handle.pollReadRec(())(_ => Kernel.nextEdge(line).map(_.toRight(())))
    )
}

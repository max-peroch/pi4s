package pi4s.linux.ffi

import cats.effect.{IO, Resource}
import fs2.Stream
import pi4s.gpio.Edge

/** How the edges of an input line are waited for, which each platform does its
  * own way.
  */
private[pi4s] trait LineEvents {

  /** The edges queued on the line's descriptor `line`, once the descriptor is
    * prepared for waiting. The preparation is undone when the scope ends,
    * before the line is closed.
    */
  def edges(line: Int): Resource[IO, Stream[IO, Edge]]
}

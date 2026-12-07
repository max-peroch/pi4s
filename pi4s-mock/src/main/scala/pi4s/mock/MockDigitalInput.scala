package pi4s.mock

import cats.effect.{Concurrent, Ref}
import cats.effect.std.{Mutex, Queue}
import cats.syntax.all.*
import fs2.Stream
import pi4s.gpio.{DigitalInput, Edge, Level, Pin}

/** A `DigitalInput` that a test drives: the level it is driven to is the level
  * it reads, and each change of level is an edge, queued in the order it
  * happened.
  */
trait MockDigitalInput[F[_]] extends DigitalInput[F] {

  /** Drives the line to `level`. Driving it to the level it is already at is
    * not an edge.
    */
  def drive(level: Level): F[Unit]
}

object MockDigitalInput {

  /** The edges are queued from the creation of the input and read by one
    * consumer: unlike a real line, a second subscriber takes edges away from
    * the first.
    */
  def make[F[_]: Concurrent](pin: Pin, initial: Level): F[MockDigitalInput[F]] =
    (
      Ref.of[F, Level](initial),
      Queue.unbounded[F, Edge],
      Mutex[F]
    ).mapN(new Impl[F](pin, _, _, _))

  private final class Impl[F[_]: Concurrent](
      val pin: Pin,
      level: Ref[F, Level],
      queue: Queue[F, Edge],
      lock: Mutex[F]
  ) extends MockDigitalInput[F] {

    def read: F[Level] = level.get

    def edges: Stream[F, Edge] = Stream.fromQueueUnterminated(queue)

    def drive(newLevel: Level): F[Unit] =
      // Under the lock, so that two drivers cannot queue their edges out of order.
      lock.lock.surround(
        level
          .getAndSet(newLevel)
          .flatMap(previous =>
            Edge.between(previous, newLevel).traverse_(queue.offer)
          )
      )
  }
}

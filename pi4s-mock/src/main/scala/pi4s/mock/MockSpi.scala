package pi4s.mock

import cats.MonadThrow
import cats.effect.Ref
import cats.syntax.all.*
import pi4s.HardwareError
import pi4s.spi.Spi
import scala.collection.immutable.Queue
import scodec.bits.ByteVector

/** An `Spi` device that records every transfer and answers each with the next
  * response a test queued with `respondWith`, which must be as long as the
  * bytes sent. A transfer with no response queued, or of another length, fails
  * with `HardwareError.Unexpected`.
  */
trait MockSpi[F[_]] extends Spi[F] {

  /** Queues the bytes the next transfer clocks in. */
  def respondWith(bytes: ByteVector): F[Unit]

  /** The bytes of every transfer, oldest first. */
  def transfers: F[Vector[ByteVector]]
}

object MockSpi {

  def make[F[_]: {Ref.Make, MonadThrow}]: F[MockSpi[F]] =
    Ref.of[F, State](State(Queue.empty, Vector.empty)).map(new Impl[F](_))

  private final case class State(
      responses: Queue[ByteVector],
      transfers: Vector[ByteVector]
  )

  private final class Impl[F[_]](state: Ref[F, State])(using F: MonadThrow[F])
      extends MockSpi[F] {

    def respondWith(bytes: ByteVector): F[Unit] =
      state.update(s => s.copy(responses = s.responses.enqueue(bytes)))

    def transfers: F[Vector[ByteVector]] = state.get.map(_.transfers)

    /** A transfer of no bytes is no message, as on the bus: it is not recorded.
      */
    def transfer(out: ByteVector): F[ByteVector] =
      if (out.isEmpty) F.pure(ByteVector.empty)
      else
        state
          .modify { s =>
            val recorded = s.copy(transfers = s.transfers :+ out)
            s.responses.dequeueOption match {
              case Some((response, rest)) if response.size == out.size =>
                (recorded.copy(responses = rest), Right(response))
              case Some((response, _)) =>
                (
                  recorded,
                  Left(
                    HardwareError.Unexpected(
                      s"Transfer of ${out.size} bytes, but ${response.size} queued"
                    )
                  )
                )
              case None =>
                (
                  recorded,
                  Left(
                    HardwareError.Unexpected(
                      s"Transfer of ${out.size} bytes, but no response queued"
                    )
                  )
                )
            }
          }
          .flatMap(F.fromEither)
  }
}

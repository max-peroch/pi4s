package pi4s.mock

import cats.MonadThrow
import cats.effect.Ref
import cats.syntax.all.*
import pi4s.HardwareError
import pi4s.i2c.{I2C, I2cAddress}
import scala.collection.immutable.Queue
import scodec.bits.ByteVector

/** An `I2C` device that records every transaction and answers each read with
  * the next response a test queued with `respondWith`, which must be as long as
  * the read. A read with no response queued, or of another length, fails with
  * `HardwareError.Unexpected`.
  */
trait MockI2C[F[_]] extends I2C[F] {

  /** Queues the bytes the next read, or the read of the next write-read,
    * returns.
    */
  def respondWith(bytes: ByteVector): F[Unit]

  /** Every transaction, oldest first. */
  def transactions: F[Vector[I2cTransaction]]
}

object MockI2C {

  def make[F[_]: {Ref.Make, MonadThrow}](address: I2cAddress): F[MockI2C[F]] =
    Ref
      .of[F, State](State(Queue.empty, Vector.empty))
      .map(new Impl[F](address, _))

  private final case class State(
      responses: Queue[ByteVector],
      transactions: Vector[I2cTransaction]
  )

  private final class Impl[F[_]](val address: I2cAddress, state: Ref[F, State])(
      using F: MonadThrow[F]
  ) extends MockI2C[F] {

    def respondWith(bytes: ByteVector): F[Unit] =
      state.update(s => s.copy(responses = s.responses.enqueue(bytes)))

    def transactions: F[Vector[I2cTransaction]] = state.get.map(_.transactions)

    def write(bytes: ByteVector): F[Unit] =
      record(I2cTransaction.Write(bytes))

    def read(length: Int): F[ByteVector] =
      record(I2cTransaction.Read(length)) >> answer(length)

    def writeRead(bytes: ByteVector, readLength: Int): F[ByteVector] =
      record(I2cTransaction.WriteRead(bytes, readLength)) >> answer(readLength)

    private def record(transaction: I2cTransaction): F[Unit] =
      state.update(s => s.copy(transactions = s.transactions :+ transaction))

    /** The next response, if it is `length` bytes: a read of none is no
      * message, as on the bus.
      */
    private def answer(length: Int): F[ByteVector] =
      if (length == 0) F.pure(ByteVector.empty)
      else
        state
          .modify { s =>
            s.responses.dequeueOption match {
              case Some((response, rest)) if response.size == length.toLong =>
                (s.copy(responses = rest), Right(response))
              case Some((response, _)) =>
                (
                  s,
                  Left(
                    HardwareError.Unexpected(
                      s"Read of $length bytes, but ${response.size} queued"
                    )
                  )
                )
              case None =>
                (
                  s,
                  Left(
                    HardwareError.Unexpected(
                      s"Read of $length bytes, but no response queued"
                    )
                  )
                )
            }
          }
          .flatMap(F.fromEither)
  }
}

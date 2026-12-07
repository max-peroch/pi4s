package pi4s.mock

import cats.Functor
import cats.data.NonEmptyVector
import cats.effect.Ref
import cats.syntax.functor.*
import pi4s.gpio.{DigitalOutput, Level, Pin}

/** A `DigitalOutput` that records every level written to it. */
trait MockDigitalOutput[F[_]] extends DigitalOutput[F] {

  /** Every level, oldest first, starting with the initial one. */
  def history: F[NonEmptyVector[Level]]
}

object MockDigitalOutput {

  def make[F[_]: {Ref.Make, Functor}](
      pin: Pin,
      initial: Level
  ): F[MockDigitalOutput[F]] =
    Ref
      .of[F, NonEmptyVector[Level]](NonEmptyVector.one(initial))
      .map(new Impl[F](pin, _))

  private final class Impl[F[_]: Functor](
      val pin: Pin,
      levels: Ref[F, NonEmptyVector[Level]]
  ) extends MockDigitalOutput[F] {

    def write(level: Level): F[Unit] = levels.update(_ :+ level)

    def read: F[Level] = levels.get.map(_.last)

    def history: F[NonEmptyVector[Level]] = levels.get
  }
}

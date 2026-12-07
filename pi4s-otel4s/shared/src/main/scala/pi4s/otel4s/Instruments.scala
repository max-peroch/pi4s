package pi4s.otel4s

import cats.effect.{Clock, MonadCancelThrow}
import cats.syntax.all.*
import org.typelevel.otel4s.Attribute
import org.typelevel.otel4s.metrics.{Counter, Histogram, Meter}
import org.typelevel.otel4s.trace.Tracer

import scala.concurrent.duration.*

/** Runs an operation in a span and records how long it took, and how it ended.
  * The attributes say where (a pin, an address, a length), never what: the
  * bytes read from or written to a device are not recorded.
  */
private[otel4s] final class Instruments[F[_]: MonadCancelThrow: Clock](
    tracer: Tracer[F],
    duration: Histogram[F, Double],
    failures: Counter[F, Long],
    val edges: Counter[F, Long]
) {

  def observe[A](operation: String, attributes: Attribute[?]*)(
      fa: F[A]
  ): F[A] =
    tracer
      .spanBuilder(s"pi4s.$operation")
      .addAttributes(attributes*)
      .build
      .surround(timed(operation, attributes)(fa))

  private def timed[A](operation: String, attributes: Seq[Attribute[?]])(
      fa: F[A]
  ): F[A] =
    for {
      start <- Clock[F].monotonic
      done  <- fa.attempt
      end   <- Clock[F].monotonic
      tags = Attribute("pi4s.operation", operation) +: attributes
      _ <- duration.record(
        (end - start).toUnit(MILLISECONDS),
        (Attribute("pi4s.result", if (done.isRight) "ok" else "error") +: tags)*
      )
      _ <- done.swap.toOption.traverse_(error =>
        failures.add(
          1L,
          (Attribute("error.type", error.getClass.getSimpleName) +: tags)*
        )
      )
      a <- done.pure[F].rethrow
    } yield a
}

private[otel4s] object Instruments {

  def make[F[_]: MonadCancelThrow: Clock](
      tracer: Tracer[F],
      meter: Meter[F]
  ): F[Instruments[F]] =
    for {
      duration <- meter
        .histogram[Double]("pi4s.operation.duration")
        .withUnit("ms")
        .withDescription("A call to the hardware, by operation and result")
        .create
      failures <- meter
        .counter[Long]("pi4s.operation.failures")
        .withDescription("Calls to the hardware that failed, by error")
        .create
      edges <- meter
        .counter[Long]("pi4s.gpio.edges")
        .withDescription("Edges seen on an input, by pin and direction")
        .create
    } yield new Instruments(tracer, duration, failures, edges)
}

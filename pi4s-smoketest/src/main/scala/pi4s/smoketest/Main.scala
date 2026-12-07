package pi4s.smoketest

import cats.effect.{ExitCode, IO, IOApp}
import cats.effect.std.Console
import cats.syntax.all.*
import pi4s.LinuxPi
import scala.concurrent.duration.*

/** Run this on a Raspberry Pi, wired as `--wiring` says. */
object Main extends IOApp {

  private val CheckTimeout = 15.seconds

  def run(args: List[String]): IO[ExitCode] =
    Options.parse(args) match {
      case Left(problem)  => Console[IO].errorln(problem).as(ExitCode(2))
      case Right(options) =>
        options.mode match {
          case Mode.Help       => IO.println(Options.usage).as(ExitCode.Success)
          case Mode.ShowWiring =>
            IO.println(options.wiring.describe).as(ExitCode.Success)
          case Mode.ListChecks =>
            IO.println(Checks.names.mkString("\n")).as(ExitCode.Success)
          case Mode.Run => runChecks(options)
        }
    }

  private def runChecks(options: Options): IO[ExitCode] = {
    val unknown =
      options.only.getOrElse(Set.empty).filterNot(Checks.names.contains)
    if (unknown.nonEmpty)
      Console[IO]
        .errorln(
          s"No such check: ${unknown.mkString(", ")}. The checks are ${Checks.names.mkString(", ")}."
        )
        .as(ExitCode(2))
    else
      LinuxPi.detect.attempt.flatMap {
        case Left(error) =>
          Console[IO]
            .errorln(s"No Raspberry Pi GPIO chip to use: ${error.getMessage}")
            .as(ExitCode.Error)
        case Right(pi) =>
          Checks
            .all(pi, options)
            .traverse(check =>
              Runner.execute(check, CheckTimeout).map(check -> _)
            )
            .flatMap(results =>
              IO.println(Report.render(results))
                .as(
                  if (Report.failed(results)) ExitCode.Error
                  else ExitCode.Success
                )
            )
      }
  }
}

package pi4s.smoketest

object Report {

  /** One line per check, and a total. */
  def render(results: List[(Check, Outcome)]): String = {
    val width = results.map(_._1.name.length).maxOption.getOrElse(0)
    val lines = results.map { case (check, outcome) =>
      val (label, text) = outcome match {
        case Outcome.Passed(detail) => ("PASS", detail)
        case Outcome.Failed(reason) => ("FAIL", reason)
        case Outcome.Skipped(why)   => ("SKIP", why)
      }
      s"$label  ${check.name.padTo(width, ' ')}  $text"
    }
    (lines :+ "" :+ summary(results)).mkString("\n")
  }

  def summary(results: List[(Check, Outcome)]): String = {
    val outcomes = results.map(_._2)
    val passed   = outcomes.count(_.isInstanceOf[Outcome.Passed])
    val failed   = outcomes.count(_.isInstanceOf[Outcome.Failed])
    val skipped  = outcomes.count(_.isInstanceOf[Outcome.Skipped])
    s"$passed passed, $failed failed, $skipped skipped"
  }

  /** 1 if a check failed, else 0: a board where nothing could be checked has
    * not been shown to work, but has not failed either.
    */
  def failed(results: List[(Check, Outcome)]): Boolean =
    results.exists(_._2.isInstanceOf[Outcome.Failed])
}

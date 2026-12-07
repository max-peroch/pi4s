package pi4s.smoketest

/** What a check came to. */
enum Outcome {
  case Passed(detail: String)
  case Failed(reason: String)
  case Skipped(why: String)
}

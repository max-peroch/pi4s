package pi4s.gpio

/** A change of level on an input line. */
enum Edge {
  case Rising, Falling
}

object Edge {

  /** The edge that takes a line from one level to another, if they differ. */
  def between(from: Level, to: Level): Option[Edge] = (from, to) match {
    case (Level.Low, Level.High) => Some(Rising)
    case (Level.High, Level.Low) => Some(Falling)
    case _                       => None
  }
}

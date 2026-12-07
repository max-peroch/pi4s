package pi4s.gpio

enum Level {
  case Low, High

  def inverted: Level = this match {
    case Low  => High
    case High => Low
  }
}

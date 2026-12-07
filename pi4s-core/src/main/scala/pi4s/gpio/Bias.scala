package pi4s.gpio

/** The resistor that holds an input line at a level while nothing drives it. */
enum Bias {
  case PullUp, PullDown, Disabled
}

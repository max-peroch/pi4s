package pi4s.linux.uapi

import pi4s.gpio.{Bias, Level}

/** How a line is requested from the kernel. */
private[pi4s] enum LineMode {

  /** Driven, starting at `initial`. */
  case Output(initial: Level)

  /** Read, with `bias` on the line, and the kernel queueing an event for each
    * edge.
    */
  case Input(bias: Bias)
}

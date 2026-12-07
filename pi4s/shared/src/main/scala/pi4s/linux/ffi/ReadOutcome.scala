package pi4s.linux.ffi

/** What one `read` of a non-blocking descriptor came to. */
private[pi4s] enum ReadOutcome {

  /** The whole of what was asked for. */
  case Data(bytes: Array[Byte])

  /** Nothing there yet. */
  case Empty

  /** A signal arrived first: the call is made again. */
  case Interrupted
}

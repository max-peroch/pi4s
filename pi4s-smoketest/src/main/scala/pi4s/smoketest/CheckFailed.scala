package pi4s.smoketest

/** A check ran, and what it found is not what a working board gives. */
final class CheckFailed(val reason: String) extends Exception(reason)

package pi4s.drivers.tsl2561

/** The two photodiodes' counts: `broadband` sees visible and infrared light,
  * `infrared` only infrared.
  */
final case class Reading(broadband: Int, infrared: Int)

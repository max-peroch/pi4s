package pi4s.mock

import cats.data.NonEmptyVector
import cats.effect.IO
import munit.CatsEffectSuite
import pi4s.gpio.{Level, Pin}

class MockDigitalOutputSuite extends CatsEffectSuite {

  private val pin: Pin = Pin(17).fold(message => fail(message), identity)

  test("reads the initial level before any write") {
    MockDigitalOutput
      .make[IO](pin, Level.Low)
      .flatMap(_.read)
      .assertEquals(Level.Low)
  }

  test("reads the level last written") {
    for {
      output <- MockDigitalOutput.make[IO](pin, Level.Low)
      _      <- output.write(Level.High)
      level  <- output.read
    } yield assertEquals(level, Level.High)
  }

  test("records every level in order, the initial one first") {
    for {
      output  <- MockDigitalOutput.make[IO](pin, Level.Low)
      _       <- output.write(Level.High)
      _       <- output.write(Level.Low)
      history <- output.history
    } yield assertEquals(
      history,
      NonEmptyVector.of(Level.Low, Level.High, Level.Low)
    )
  }

  test("a pin offset is not negative") {
    assert(Pin(-1).isLeft)
  }
}

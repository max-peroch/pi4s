package pi4s.mock

import cats.effect.IO
import munit.CatsEffectSuite
import pi4s.gpio.{Edge, Level, Pin}

class MockDigitalInputSuite extends CatsEffectSuite {

  private val pin: Pin = Pin(27).fold(message => fail(message), identity)

  test("reads the initial level before it is driven") {
    MockDigitalInput
      .make[IO](pin, Level.High)
      .flatMap(_.read)
      .assertEquals(Level.High)
  }

  test("reads the level it was driven to") {
    for {
      input <- MockDigitalInput.make[IO](pin, Level.Low)
      _     <- input.drive(Level.High)
      level <- input.read
    } yield assertEquals(level, Level.High)
  }

  test("emits the edges in the order of the changes of level") {
    for {
      input <- MockDigitalInput.make[IO](pin, Level.Low)
      _     <- input.drive(Level.High)
      _     <- input.drive(Level.Low)
      _     <- input.drive(Level.High)
      edges <- input.edges.take(3).compile.toList
    } yield assertEquals(edges, List(Edge.Rising, Edge.Falling, Edge.Rising))
  }

  test("driving the level it is already at is not an edge") {
    for {
      input <- MockDigitalInput.make[IO](pin, Level.Low)
      _     <- input.drive(Level.Low)
      _     <- input.drive(Level.High)
      _     <- input.drive(Level.High)
      _     <- input.drive(Level.Low)
      edges <- input.edges.take(2).compile.toList
    } yield assertEquals(edges, List(Edge.Rising, Edge.Falling))
  }

  test("an edge driven while a consumer waits reaches it") {
    for {
      input    <- MockDigitalInput.make[IO](pin, Level.Low)
      consumer <- input.edges.head.compile.lastOrError.start
      _        <- input.drive(Level.High)
      edge     <- consumer.joinWithNever
    } yield assertEquals(edge, Edge.Rising)
  }
}

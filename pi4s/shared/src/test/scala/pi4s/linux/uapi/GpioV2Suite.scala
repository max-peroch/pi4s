package pi4s.linux.uapi

import java.nio.{ByteBuffer, ByteOrder}
import munit.FunSuite
import pi4s.gpio.{Bias, Edge, Level}

/** The numbers below are what `scripts/gpio-layout/check.c` prints against the
  * kernel's `linux/gpio.h`.
  */
class GpioV2Suite extends FunSuite {

  private def wrap(bytes: Array[Byte]): ByteBuffer =
    ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)

  test("the sizes of the structs are the kernel's") {
    assertEquals(GpioV2.ChipInfoSize, 68)
    assertEquals(GpioV2.LineRequestSize, 592)
    assertEquals(GpioV2.LineValuesSize, 16)
    assertEquals(GpioV2.LineEventSize, 48)
  }

  test("the ioctl numbers are the kernel's") {
    assertEquals(GpioV2.GetChipInfo, 2151986177L)
    assertEquals(GpioV2.GetLine, 3260068871L)
    assertEquals(GpioV2.GetValues, 3222320142L)
    assertEquals(GpioV2.SetValues, 3222320143L)
  }

  test(
    "an output request sets the offset, the consumer, the flag and the initial level"
  ) {
    val request =
      wrap(GpioV2.lineRequest(17, "pi4s", LineMode.Output(Level.High)))
    assertEquals(request.getInt(0), 17)
    assertEquals(request.get(256).toInt, 'p'.toInt)
    assertEquals(request.get(260).toInt, 0)
    assertEquals(request.getLong(288), 1L << 3)
    assertEquals(request.getInt(296), 1)
    assertEquals(request.getInt(320), 2)
    assertEquals(request.getLong(328), 1L)
    assertEquals(request.getLong(336), 1L)
    assertEquals(request.getInt(560), 1)
  }

  test("an output request starting low has a zero value and a mask of one") {
    val request =
      wrap(GpioV2.lineRequest(4, "pi4s", LineMode.Output(Level.Low)))
    assertEquals(request.getLong(328), 0L)
    assertEquals(request.getLong(336), 1L)
  }

  test(
    "an input request asks for both edges and the bias, and has no attribute"
  ) {
    val flags = (bias: Bias) =>
      wrap(GpioV2.lineRequest(4, "pi4s", LineMode.Input(bias))).getLong(288)
    val edges = (1L << 2) | (1L << 4) | (1L << 5)
    assertEquals(flags(Bias.PullUp), edges | (1L << 8))
    assertEquals(flags(Bias.PullDown), edges | (1L << 9))
    assertEquals(flags(Bias.Disabled), edges | (1L << 10))
    assertEquals(
      wrap(GpioV2.lineRequest(4, "pi4s", LineMode.Input(Bias.PullUp)))
        .getInt(296),
      0
    )
  }

  test("a consumer longer than the field is cut, and stays NUL-terminated") {
    val request =
      GpioV2.lineRequest(4, "x" * 100, LineMode.Input(Bias.Disabled))
    assertEquals(request(256 + 30).toInt, 'x'.toInt)
    assertEquals(request(256 + 31).toInt, 0)
  }

  test("the descriptor is read where the kernel writes it") {
    val request = new Array[Byte](GpioV2.LineRequestSize)
    wrap(request).putInt(588, 7)
    assertEquals(GpioV2.requestedFd(request), 7)
  }

  test("values are written and read through bit zero") {
    assertEquals(GpioV2.levelFrom(GpioV2.valuesFrom(Level.High)), Level.High)
    assertEquals(GpioV2.levelFrom(GpioV2.valuesFrom(Level.Low)), Level.Low)
    assertEquals(wrap(GpioV2.valuesFrom(Level.High)).getLong(8), 1L)
  }

  test("the chip's name and label are read up to their NUL") {
    val bytes = new Array[Byte](GpioV2.ChipInfoSize)
    "gpiochip4".getBytes("UTF-8").copyToArray(bytes, 0)
    "pinctrl-rp1".getBytes("UTF-8").copyToArray(bytes, 32)
    wrap(bytes).putInt(64, 54)
    assertEquals(
      GpioV2.chipInfo(bytes),
      ChipInfo("gpiochip4", "pinctrl-rp1", 54)
    )
  }

  test("an event is rising, falling, or unknown") {
    val event = (id: Int) => {
      val bytes = new Array[Byte](GpioV2.LineEventSize)
      wrap(bytes).putInt(8, id)
      bytes
    }
    assertEquals(GpioV2.event(event(1)), Right(Edge.Rising))
    assertEquals(GpioV2.event(event(2)), Right(Edge.Falling))
    assert(GpioV2.event(event(9)).isLeft)
  }
}

#include <stdio.h>
#include <stddef.h>
#include <linux/types.h>
#include <linux/const.h>
#include <linux/ioctl.h>
#include <linux/spi/spidev.h>
#define P(x) printf(#x " = %lu\n", (unsigned long)(x))
int main(void) {
  P(sizeof(struct spi_ioc_transfer)); P(offsetof(struct spi_ioc_transfer,tx_buf)); P(offsetof(struct spi_ioc_transfer,rx_buf)); P(offsetof(struct spi_ioc_transfer,len)); P(offsetof(struct spi_ioc_transfer,speed_hz)); P(offsetof(struct spi_ioc_transfer,bits_per_word));
  P(SPI_IOC_WR_MODE); P(SPI_IOC_WR_BITS_PER_WORD); P(SPI_IOC_WR_MAX_SPEED_HZ); P(SPI_IOC_MESSAGE(1)); P(SPI_MODE_0); P(SPI_MODE_1); P(SPI_MODE_2); P(SPI_MODE_3);
  return 0; }

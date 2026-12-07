#include <stdio.h>
#include <stddef.h>
#include <linux/types.h>
#include <linux/const.h>
#include <linux/i2c.h>
#include <linux/i2c-dev.h>
#define P(x) printf(#x " = %lu\n", (unsigned long)(x))
int main(void) {
  P(sizeof(struct i2c_msg)); P(offsetof(struct i2c_msg,addr)); P(offsetof(struct i2c_msg,flags)); P(offsetof(struct i2c_msg,len)); P(offsetof(struct i2c_msg,buf));
  P(sizeof(struct i2c_rdwr_ioctl_data)); P(offsetof(struct i2c_rdwr_ioctl_data,msgs)); P(offsetof(struct i2c_rdwr_ioctl_data,nmsgs));
  P(I2C_RDWR); P(I2C_M_RD); P(I2C_RDWR_IOCTL_MAX_MSGS);
  return 0; }

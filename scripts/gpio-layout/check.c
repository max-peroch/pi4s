#include <stdio.h>
#include <stddef.h>
#include <linux/types.h>
#include <linux/const.h>
#include <linux/ioctl.h>
#include <linux/gpio.h>
#define P(x) printf(#x " = %lu\n", (unsigned long)(x))
int main(void) {
  P(sizeof(struct gpiochip_info)); P(offsetof(struct gpiochip_info,label)); P(offsetof(struct gpiochip_info,lines));
  P(sizeof(struct gpio_v2_line_attribute));
  P(sizeof(struct gpio_v2_line_config_attribute)); P(offsetof(struct gpio_v2_line_config_attribute,mask));
  P(sizeof(struct gpio_v2_line_config)); P(offsetof(struct gpio_v2_line_config,num_attrs)); P(offsetof(struct gpio_v2_line_config,attrs));
  P(sizeof(struct gpio_v2_line_request)); P(offsetof(struct gpio_v2_line_request,consumer)); P(offsetof(struct gpio_v2_line_request,config));
  P(offsetof(struct gpio_v2_line_request,num_lines)); P(offsetof(struct gpio_v2_line_request,event_buffer_size)); P(offsetof(struct gpio_v2_line_request,fd));
  P(sizeof(struct gpio_v2_line_values)); P(offsetof(struct gpio_v2_line_values,mask));
  P(sizeof(struct gpio_v2_line_event)); P(offsetof(struct gpio_v2_line_event,id)); P(offsetof(struct gpio_v2_line_event,offset));
  P(GPIO_GET_CHIPINFO_IOCTL); P(GPIO_V2_GET_LINE_IOCTL); P(GPIO_V2_LINE_SET_VALUES_IOCTL); P(GPIO_V2_LINE_GET_VALUES_IOCTL);
  P(GPIO_V2_LINE_FLAG_INPUT); P(GPIO_V2_LINE_FLAG_OUTPUT); P(GPIO_V2_LINE_FLAG_EDGE_RISING); P(GPIO_V2_LINE_FLAG_EDGE_FALLING);
  P(GPIO_V2_LINE_FLAG_BIAS_PULL_UP); P(GPIO_V2_LINE_FLAG_BIAS_PULL_DOWN); P(GPIO_V2_LINE_FLAG_BIAS_DISABLED);
  P(GPIO_V2_LINE_EVENT_RISING_EDGE); P(GPIO_V2_LINE_EVENT_FALLING_EDGE); P(GPIO_V2_LINE_ATTR_ID_OUTPUT_VALUES);
  return 0; }

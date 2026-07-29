package com.babata.chip;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.babata.chip.config.Pin2PinHandoffProperties;

@MapperScan("com.babata.chip.repository.mapper")
@EnableScheduling
@SpringBootApplication
@EnableConfigurationProperties(Pin2PinHandoffProperties.class)
public class ChipApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChipApplication.class, args);
    }
}

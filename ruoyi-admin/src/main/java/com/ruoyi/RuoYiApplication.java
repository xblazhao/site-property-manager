package com.ruoyi;

import com.ruoyi.wuye.config.AppConfig;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

/** RuoYi-Vue application entry. The identity source is the existing property account directory. */
@SpringBootApplication(exclude = {DataSourceAutoConfiguration.class, UserDetailsServiceAutoConfiguration.class})
@MapperScan("com.ruoyi.system.mapper")
public class RuoYiApplication {
    public static void main(String[] args) {
        var config = new AppConfig();
        System.setProperty("server.address", config.get("app.bindAddress"));
        if (args.length > 0 && args[0].matches("[0-9]+")) System.setProperty("server.port", args[0]);
        SpringApplication.run(RuoYiApplication.class, args);
    }
}

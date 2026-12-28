package com.ruoyi.config;

import com.ruoyi.wuye.config.AppConfig;
import com.ruoyi.wuye.dao.BusinessRecordDao;
import com.ruoyi.wuye.service.BusinessService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;


@Configuration
public class PropertyConfiguration {
    @Bean
    AppConfig propertyConfig(@Value("${server.address}") String address) {
        var config = new AppConfig();
        if (!config.getBoolean("app.cookieSecure") && !Set.of("127.0.0.1", "::1", "localhost").contains(address)) {
            throw new IllegalStateException("非回环地址必须使用安全 Cookie 和 HTTPS 代理");
        }
        return config;
    }

    @Bean(destroyMethod = "close")
    BusinessRecordDao records(AppConfig config) throws IOException {
        return new BusinessRecordDao(config);
    }

    @Bean(destroyMethod = "")
    DataSource dataSource(BusinessRecordDao dao) {
        return dao.dataSource();
    }

    @Bean(destroyMethod = "")
    BusinessService businessService(AppConfig config, BusinessRecordDao dao,
                                    @Value("${wuye.data}") String directory) throws IOException {
        return new BusinessService(Path.of(directory), config, dao);
    }

    @Bean
    WebMvcConfigurer externalUi(@Value("${wuye.ui}") String directory) {
        if (directory.isBlank()) return new WebMvcConfigurer() {};
        Path root = Path.of(directory).toAbsolutePath().normalize();
        if (!Files.isRegularFile(root.resolve("index.html"))) {
            throw new IllegalStateException("WUYE_UI_DIR 下缺少构建后的 index.html");
        }
        return new WebMvcConfigurer() {
            @Override
            public void addResourceHandlers(ResourceHandlerRegistry registry) {
                registry.addResourceHandler("/index.html", "/mark.svg").addResourceLocations(root.toUri().toString());
                for (String folder : Set.of("assets", "vendor")) {
                    registry.addResourceHandler("/" + folder + "/**")
                            .addResourceLocations(root.resolve(folder).toUri().toString());
                }
            }

            @Override
            public void addViewControllers(ViewControllerRegistry registry) {
                registry.addViewController("/").setViewName("forward:/index.html");
            }
        };
    }
}

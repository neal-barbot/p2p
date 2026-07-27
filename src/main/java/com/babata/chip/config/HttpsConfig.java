package com.babata.chip.config;

import org.apache.catalina.Context;
import org.apache.catalina.connector.Connector;
import org.apache.tomcat.util.descriptor.web.SecurityCollection;
import org.apache.tomcat.util.descriptor.web.SecurityConstraint;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.servlet.server.ServletWebServerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

//@Configuration
//public class HttpsConfig {
//
//    // HTTP端口（如8080）
//    private static final int HTTP_PORT = 8080;
//    // HTTPS端口（与配置文件一致）
//    private static final int HTTPS_PORT = 443;
//
//    /**
//     * 配置HTTP连接器，接收HTTP请求
//     */
//    @Bean
//    public Connector httpConnector() {
//        Connector connector = new Connector("org.apache.coyote.http11.Http11NioProtocol");
//        connector.setPort(HTTP_PORT);
//        // 将HTTP请求重定向到HTTPS
//        connector.setScheme("http");
//        connector.setSecure(false);
//        connector.setRedirectPort(HTTPS_PORT);
//        return connector;
//    }
//
//    /**
//     * 注册连接器到Tomcat
//     */
//    @Bean
//    public ServletWebServerFactory servletWebServerFactory() {
//        TomcatServletWebServerFactory tomcat = new TomcatServletWebServerFactory() {
//            @Override
//            protected void postProcessContext(Context context) {
//                // 配置安全约束，强制HTTPS
//                SecurityConstraint securityConstraint = new SecurityConstraint();
//                securityConstraint.setUserConstraint("CONFIDENTIAL");
//                SecurityCollection collection = new SecurityCollection();
//                collection.addPattern("/*");
//                securityConstraint.addCollection(collection);
//                context.addConstraint(securityConstraint);
//            }
//        };
//        tomcat.addAdditionalTomcatConnectors(httpConnector());
//        return tomcat;
//    }
//}
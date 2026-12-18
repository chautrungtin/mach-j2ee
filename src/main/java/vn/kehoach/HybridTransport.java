package vn.kehoach;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
@Profile("hybrid")
class HybridTransport {
    HybridTransport(Environment env, HikariDataSource pool) {
        verifyPool(env,pool);
        validate(env, Runtime.version().feature(), System.getProperty("jdk.tls.namedGroups"),
                System.getProperty("jdk.tls.client.protocols"));
    }

    static void verifyPool(Environment env, HikariDataSource pool) {
        if (!env.getRequiredProperty("spring.datasource.url").equals(pool.getJdbcUrl())
                || pool.getDataSource() != null || pool.getDataSourceClassName() != null
                || pool.getDataSourceJNDI() != null || !pool.getDataSourceProperties().isEmpty()) {
            throw new IllegalStateException("Không cho phép thay cấu hình kết nối hybrid qua Hikari.");
        }
    }

    static void validate(Environment env, int javaVersion, String groups, String protocols) {
        String jdbc = env.getRequiredProperty("spring.datasource.url");
        if (!env.matchesProfiles("prod") || env.matchesProfiles("demo")
                || javaVersion < 25 || !"X25519MLKEM768".equals(groups)
                || !"TLSv1.3".equals(protocols)
                || !env.getProperty("app.dual-approval", Boolean.class, false)
                || !env.getProperty("server.servlet.session.cookie.secure", Boolean.class, false)
                || !"TLS_AES_256_GCM_SHA384,TLS_CHACHA20_POLY1305_SHA256".equals(env.getProperty("server.ssl.ciphers"))
                || !env.getProperty("server.ssl.enabled", Boolean.class, false)
                || !"TLSv1.3".equals(env.getProperty("server.ssl.enabled-protocols"))
                || !"need".equals(env.getProperty("server.ssl.client-auth"))
                || !jdbc.matches("jdbc:postgresql://[a-zA-Z0-9.-]+:5432/kehoach[?]sslmode=verify-full"
                        + "&sslrootcert=/run/secrets/ca[.]crt&sslcert=/run/secrets/client[.]crt"
                        + "&sslkey=/run/secrets/client[.]pk8")) {
            throw new IllegalStateException("Cấu hình hybrid yêu cầu prod, Java 25+, TLS 1.3, "
                    + "X25519MLKEM768 và xác thực chứng thư hai chiều.");
        }
    }
}

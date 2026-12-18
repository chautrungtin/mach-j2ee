package vn.kehoach;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class HybridTransportTest {
    @ParameterizedTest
    @ValueSource(strings={"url","properties","jndi","dataSourceClass"})
    void rejectsHikariOverride(String key) {
        var env = new MockEnvironment().withProperty("spring.datasource.url","jdbc:postgresql://db/kehoach");
        try(var pool = new com.zaxxer.hikari.HikariDataSource()) {
            pool.setJdbcUrl(env.getRequiredProperty("spring.datasource.url"));
            assertDoesNotThrow(()->HybridTransport.verifyPool(env,pool));
            switch(key) {
                case "url" -> pool.setJdbcUrl("jdbc:postgresql://other/kehoach");
                case "properties" -> pool.addDataSourceProperty("sslmode","disable");
                case "jndi" -> pool.setDataSourceJNDI("alternate");
                case "dataSourceClass" -> pool.setDataSourceClassName("example.Other");
            }
            assertThrows(IllegalStateException.class,()->HybridTransport.verifyPool(env,pool));
        }
    }

    @ParameterizedTest
    @ValueSource(strings={"valid","java21","demo","missingProd","wrongGroup","fallback","tls12","client",
            "server.ssl.enabled","server.ssl.client-auth","server.ssl.enabled-protocols","jdbc","duplicate","app.dual-approval","server.servlet.session.cookie.secure","server.ssl.ciphers"})
    void policy(String variant) {
        var env = new MockEnvironment();
        env.setActiveProfiles("hybrid",variant.equals("missingProd")?"other":"prod");
        if (variant.equals("demo")) env.addActiveProfile("demo");
        env.setProperty("server.ssl.enabled","true");
        env.setProperty("server.ssl.client-auth","need");
        env.setProperty("server.ssl.enabled-protocols","TLSv1.3");
        env.setProperty("app.dual-approval","true");
        env.setProperty("server.servlet.session.cookie.secure","true");
        env.setProperty("server.ssl.ciphers","TLS_AES_256_GCM_SHA384,TLS_CHACHA20_POLY1305_SHA256");
        if (variant.startsWith("server.") || variant.startsWith("app.")) env.setProperty(variant,"false");
        String url = "jdbc:postgresql://db:5432/kehoach?sslmode=verify-full&sslrootcert=/run/secrets/ca.crt"
                + "&sslcert=/run/secrets/client.crt&sslkey=/run/secrets/client.pk8";
        env.setProperty("spring.datasource.url",switch(variant) {
            case "jdbc" -> url.replace("verify-full","require");
            case "duplicate" -> url+"&sslmode=disable";
            default -> url;
        });
        String group = switch(variant) {
            case "fallback" -> "X25519MLKEM768,X25519";
            case "wrongGroup" -> "X25519";
            default -> "X25519MLKEM768";
        };
        Runnable test=()->HybridTransport.validate(env,variant.equals("java21")?21:25,group,
                variant.equals("tls12")?"TLSv1.2":variant.equals("client")?null:"TLSv1.3");
        if(variant.equals("valid")) assertDoesNotThrow(test::run);
        else assertThrows(IllegalStateException.class,test::run);
    }
}

package com.br.aurora.config;

import com.brgroup.redis.config.BrRedisConfig;
import com.brgroup.redis.config.RedisClientProperties;
import com.brgroup.redis.connection.BrLettuceConnectionFactory;
import org.apache.commons.lang3.StringUtils;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;

@SpringBootConfiguration
public class RedisConfig {


    private static final RedisClientProperties REDIS_CLIENT_PROPERTIES = BrRedisConfig.initRedisClientProperties();


    @Bean
    public RedisConnectionFactory redisConnectionFactory() {
        return new BrLettuceConnectionFactory();
    }



    @Bean(destroyMethod = "shutdown",name = "brRedissonClient")
    public RedissonClient redissonClient() {
        Config config = new Config();
        SingleServerConfig singleServerConfig = config.useSingleServer();
        singleServerConfig.setAddress(REDIS_CLIENT_PROPERTIES.getStandalone().getProxyUri())
                .setConnectTimeout(REDIS_CLIENT_PROPERTIES.getStandalone().getTimeout())
                .setKeepAlive(true)
                .setPingConnectionInterval(60000);
        if (StringUtils.isNoneBlank(REDIS_CLIENT_PROPERTIES.getStandalone().getPassword())) {
            singleServerConfig.setPassword(REDIS_CLIENT_PROPERTIES.getStandalone().getPassword());
        }
        return Redisson.create(config);
    }


}

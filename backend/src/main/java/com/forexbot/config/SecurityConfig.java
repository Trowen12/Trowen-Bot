package com.forexbot.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            ExecutionBridgeAuthenticator authenticator) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(form -> form.disable())
                .httpBasic(basic -> basic.disable())
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/mt5/health").permitAll()
                        .requestMatchers("/api/v1/mt5/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/market/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/market/**").hasRole("OPERATOR")
                        .requestMatchers(HttpMethod.POST, "/api/v1/news/events").permitAll()
                        .requestMatchers("/api/v1/news/**").hasRole("OPERATOR")
                        .requestMatchers("/api/v1/**").hasRole("OPERATOR")
                        .anyRequest().denyAll())
                .addFilterBefore(
                        new OperatorTokenFilter(authenticator),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}

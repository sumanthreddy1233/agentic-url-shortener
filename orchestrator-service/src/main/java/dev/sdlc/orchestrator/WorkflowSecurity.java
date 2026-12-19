package dev.sdlc.orchestrator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@ConditionalOnWebApplication
class WorkflowSecurity {
    @Bean
    InMemoryUserDetailsManager accounts(
            @Value("${workflow.engineer-password:${ENGINEER_PASSWORD:}}") String engineer,
            @Value("${workflow.reviewer-password:${REVIEWER_PASSWORD:}}") String reviewer) {
        var users = new InMemoryUserDetailsManager();
        if (engineer.isBlank() || reviewer.isBlank()) return users;
        if (engineer.equals(reviewer)) throw new IllegalArgumentException("Use separate account passwords");
        var encoder = PasswordEncoderFactories.createDelegatingPasswordEncoder();
        users.createUser(User.withUsername("engineer").password(encoder.encode(engineer)).roles("ENGINEER").build());
        users.createUser(User.withUsername("reviewer").password(encoder.encode(reviewer)).roles("REVIEWER").build());
        return users;
    }

    @Bean
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        return http.sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(Customizer.withDefaults())
                // Browser forms cannot set this header. Cross-origin requests have no CORS grant.
                .csrf(c -> c.ignoringRequestMatchers(request -> "1".equals(request.getHeader("X-Workflow-Request"))))
                .authorizeHttpRequests(auth -> auth
                        // Preserve the original HTTP status when Boot renders an internal error dispatch.
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/workflows/**").hasAnyRole("ENGINEER", "REVIEWER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/approvals/*/approve",
                                "/api/v1/approvals/*/reject").hasRole("REVIEWER")
                        .requestMatchers(HttpMethod.POST, "/api/v1/workflows",
                                "/api/v1/workflows/*/clarifications",
                                "/api/v1/workflows/*/replan",
                                "/api/v1/workflows/*/rollback",
                                "/api/v1/workflows/*/renew").hasRole("ENGINEER")
                        .anyRequest().denyAll())
                .build();
    }
}

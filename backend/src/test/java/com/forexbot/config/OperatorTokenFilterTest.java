package com.forexbot.config;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OperatorTokenFilterTest {
    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void validOperatorTokenCreatesOperatorRole() throws Exception {
        OperatorTokenFilter filter = new OperatorTokenFilter(
                new ExecutionBridgeAuthenticator("", "operator-secret"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Execution-Operator-Token", "operator-secret");
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertTrue(SecurityContextHolder.getContext().getAuthentication()
                .getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("ROLE_OPERATOR")));
        verify(chain).doFilter(any(), any());
    }

    @Test
    void invalidOperatorTokenDoesNotCreateAuthentication() throws Exception {
        OperatorTokenFilter filter = new OperatorTokenFilter(
                new ExecutionBridgeAuthenticator("", "operator-secret"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Execution-Operator-Token", "wrong");
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, new MockHttpServletResponse(), chain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(chain).doFilter(any(), any());
    }
}

package com.clauseguard.api;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class AccessKeyFilterTest {
    @Test
    void rejectsMissingOrWrongKeyWhenConfigured() throws Exception {
        AccessKeyFilter filter = new AccessKeyFilter("secret-passcode");
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest missing = new MockHttpServletRequest("GET", "/documents");
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(missing, res1, chain);
        assertThat(res1.getStatus()).isEqualTo(401);

        MockHttpServletRequest wrong = new MockHttpServletRequest("POST", "/documents/123/ask");
        wrong.addHeader(AccessKeyFilter.HEADER_NAME, "wrong");
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(wrong, res2, chain);
        assertThat(res2.getStatus()).isEqualTo(401);
        verifyNoInteractions(chain);
    }

    @Test
    void allowsMatchingKeyAndOptionsPreflight() throws Exception {
        AccessKeyFilter filter = new AccessKeyFilter("secret-passcode");
        FilterChain chain = mock(FilterChain.class);

        MockHttpServletRequest valid = new MockHttpServletRequest("GET", "/documents");
        valid.addHeader(AccessKeyFilter.HEADER_NAME, "secret-passcode");
        MockHttpServletResponse res1 = new MockHttpServletResponse();
        filter.doFilter(valid, res1, chain);
        verify(chain).doFilter(valid, res1);

        MockHttpServletRequest options = new MockHttpServletRequest("OPTIONS", "/documents");
        MockHttpServletResponse res2 = new MockHttpServletResponse();
        filter.doFilter(options, res2, chain);
        verify(chain).doFilter(options, res2);

        MockHttpServletRequest healthz = new MockHttpServletRequest("GET", "/healthz");
        MockHttpServletResponse res3 = new MockHttpServletResponse();
        filter.doFilter(healthz, res3, chain);
        verify(chain).doFilter(healthz, res3);
    }
}

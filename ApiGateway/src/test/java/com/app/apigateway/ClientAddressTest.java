package com.app.apigateway;

import static org.assertj.core.api.Assertions.assertThat;

import com.app.apigateway.security.ClientAddress;
import com.app.apigateway.security.TrustedHeadersRequest;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientAddressTest {

    private final ClientAddress addresses = new ClientAddress(true, "CF-Connecting-IP", "web-test");

    private static MockHttpServletRequest request(String... headers) {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1");
        for (int i = 0; i < headers.length; i += 2) {
            request.addHeader(headers[i], headers[i + 1]);
        }
        return request;
    }

    @Test
    void theWebServerSpeaksForItsVisitorOnlyWithTheSecret() {
        assertThat(addresses.of(request("X-Web-Secret", "web-test", "X-Client-Ip", "203.0.113.7")))
                .isEqualTo("203.0.113.7");
        assertThat(addresses.of(request("X-Web-Secret", "guess", "X-Client-Ip", "203.0.113.7")))
                .isEqualTo("10.0.0.1");
        assertThat(addresses.of(request("X-Client-Ip", "203.0.113.7"))).isEqualTo("10.0.0.1");
        assertThat(addresses.of(request("X-Web-Secret", "web-test", "X-Client-Ip", "not an address")))
                .isEqualTo("10.0.0.1");
    }

    @Test
    void anEmptySecretNeverMatches() {
        var closed = new ClientAddress(false, "", "");
        assertThat(closed.of(request("X-Web-Secret", "", "X-Client-Ip", "203.0.113.7"))).isEqualTo("10.0.0.1");
    }

    @Test
    void behindAProxyItReadsTheConfiguredHeaderThenTheForwardedList() {
        assertThat(addresses.of(request("CF-Connecting-IP", "198.51.100.4", "X-Forwarded-For", "192.0.2.1")))
                .isEqualTo("198.51.100.4");
        assertThat(addresses.of(request("X-Forwarded-For", "192.0.2.1, 192.0.2.2"))).isEqualTo("192.0.2.2");
        var direct = new ClientAddress(false, "CF-Connecting-IP", "");
        assertThat(direct.of(request("CF-Connecting-IP", "198.51.100.4"))).isEqualTo("10.0.0.1");
    }

    @Test
    void theWebSecretNeverReachesTheServices() {
        var forwarded = new TrustedHeadersRequest(request("X-Web-Secret", "web-test"), "203.0.113.7", "gateway", "id");
        assertThat(forwarded.getHeader("x-web-secret")).isNull();
        assertThat(forwarded.getHeaders("X-Web-Secret").hasMoreElements()).isFalse();
        assertThat(Collections.list(forwarded.getHeaderNames())).doesNotContain("X-Web-Secret");
    }
}

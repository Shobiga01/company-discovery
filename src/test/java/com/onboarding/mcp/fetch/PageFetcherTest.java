package com.onboarding.mcp.fetch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.onboarding.mcp.exception.FetchException;
import com.onboarding.mcp.model.PageContent;
import com.onboarding.mcp.search.RenderedPageExtractor;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLSession;
import org.junit.jupiter.api.Test;

class PageFetcherTest {

    private SsrfGuard createMixedGuard() {
        return new SsrfGuard(host -> {
            if ("127.0.0.1".equals(host) || "evil.internal".equals(host)) {
                return List.of(InetAddress.getByName("127.0.0.1"));
            }
            return List.of(InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34}));
        });
    }

    @Test
    void followsSafeRedirectsAndExtractsContent() {
        AtomicInteger calls = new AtomicInteger();
        PageFetcher.HttpTransport transport = request -> {
            int count = calls.incrementAndGet();
            if (count == 1) {
                return response(301, request.uri(), Map.of("Location", List.of("https://c1exchange.com/about")), "");
            }
            return response(
                    200,
                    request.uri(),
                    Map.of("Content-Type", List.of("text/html; charset=utf-8")),
                    "<html><head><title>About C1X</title></head><body><main>"
                            + "C1X is an enterprise marketing technology company founded in Pune. ".repeat(5)
                            + "</main></body></html>"
            );
        };

        RenderedPageExtractor spaExtractor = mock(RenderedPageExtractor.class);
        PageFetcher fetcher = new PageFetcher(
                createMixedGuard(),
                new HtmlContentExtractor(8000, 15),
                spaExtractor,
                transport,
                Duration.ofSeconds(10),
                1_048_576,
                3,
                8000,
                "TestBot"
        );

        PageContent page = fetcher.fetch("https://c1exchange.com");

        assertThat(page.finalUrl()).isEqualTo("https://c1exchange.com/about");
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.title()).isEqualTo("About C1X");
        verifyNoInteractions(spaExtractor);
    }

    @Test
    void blocksRedirectToPrivateOrLoopbackHost() {
        PageFetcher.HttpTransport transport = request ->
                response(302, request.uri(), Map.of("Location", List.of("http://127.0.0.1/secret")), "");

        PageFetcher fetcher = new PageFetcher(
                createMixedGuard(),
                new HtmlContentExtractor(8000, 15),
                url -> Optional.empty(),
                transport,
                Duration.ofSeconds(10),
                1_048_576,
                3,
                8000,
                "TestBot"
        );

        assertThatThrownBy(() -> fetcher.fetch("https://c1exchange.com"))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("Blocked non-public IP");
    }

    @Test
    void rejectsNonTextContentType() {
        PageFetcher.HttpTransport transport = request ->
                response(200, request.uri(), Map.of("Content-Type", List.of("application/pdf")), "%PDF-1.4");

        PageFetcher fetcher = new PageFetcher(
                createMixedGuard(),
                new HtmlContentExtractor(8000, 15),
                url -> Optional.empty(),
                transport,
                Duration.ofSeconds(10),
                1_048_576,
                3,
                8000,
                "TestBot"
        );

        assertThatThrownBy(() -> fetcher.fetch("https://c1exchange.com/deck.pdf"))
                .isInstanceOf(FetchException.class)
                .hasMessageContaining("Unsupported content type");
    }

    @Test
    void usesRenderedFallbackWhenHtmlLooksLikeEmptySpaShell() {
        PageFetcher.HttpTransport transport = request -> response(
                200,
                request.uri(),
                Map.of("Content-Type", List.of("text/html")),
                "<html><head><title>SPA App</title></head><body><div id='root'></div></body></html>"
        );
        RenderedPageExtractor spaExtractor = mock(RenderedPageExtractor.class);
        when(spaExtractor.extractRenderedText("https://spa.example.com/"))
                .thenReturn(Optional.of("Rendered product catalog and company overview from SPA."));

        PageFetcher fetcher = new PageFetcher(
                createMixedGuard(),
                new HtmlContentExtractor(8000, 15),
                spaExtractor,
                transport,
                Duration.ofSeconds(10),
                1_048_576,
                3,
                8000,
                "TestBot"
        );

        PageContent page = fetcher.fetch("https://spa.example.com/");

        assertThat(page.content()).isEqualTo("Rendered product catalog and company overview from SPA.");
    }

    private HttpResponse<InputStream> response(
            int status,
            URI uri,
            Map<String, List<String>> headers,
            String body
    ) {
        HttpHeaders httpHeaders = HttpHeaders.of(headers, (k, v) -> true);
        InputStream stream = new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
        return new HttpResponse<>() {
            @Override
            public int statusCode() {
                return status;
            }

            @Override
            public HttpRequest request() {
                return HttpRequest.newBuilder(uri).build();
            }

            @Override
            public Optional<HttpResponse<InputStream>> previousResponse() {
                return Optional.empty();
            }

            @Override
            public HttpHeaders headers() {
                return httpHeaders;
            }

            @Override
            public InputStream body() {
                return stream;
            }

            @Override
            public Optional<SSLSession> sslSession() {
                return Optional.empty();
            }

            @Override
            public URI uri() {
                return uri;
            }

            @Override
            public HttpClient.Version version() {
                return HttpClient.Version.HTTP_1_1;
            }
        };
    }
}

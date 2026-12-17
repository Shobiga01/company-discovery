package com.onboarding.mcp.search;

import java.util.Optional;


public interface RenderedPageExtractor {


    Optional<String> extractRenderedText(String url);
}

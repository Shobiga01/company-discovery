package com.onboarding.mcp.search;

import com.onboarding.mcp.model.SearchHit;
import java.util.List;


public interface SearchClient {


    List<SearchHit> search(String query);


    List<SearchHit> search(String query, int maxResults);
}

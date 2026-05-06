package com.udacity.webcrawler;

import com.google.common.collect.ConcurrentHashMultiset;
import com.google.common.collect.Multiset;
import com.udacity.webcrawler.json.CrawlResult;
import com.udacity.webcrawler.parser.PageParser;
import com.udacity.webcrawler.parser.PageParserFactory;

import javax.inject.Inject;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveAction;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A concrete implementation of {@link WebCrawler} that runs multiple threads on a
 * {@link ForkJoinPool} to fetch and process multiple web pages in parallel.
 */
final class ParallelWebCrawler implements WebCrawler {

  private final Clock clock;
  private final Duration timeout;
  private final int popularWordCount;
  private final ForkJoinPool pool;
  private final PageParserFactory parserFactory;
  private final List<Pattern> ignoredUrls;
  private final int maxDepth;

  @Inject
  ParallelWebCrawler(
          Clock clock,
          @Timeout Duration timeout,
          @PopularWordCount int popularWordCount,
          @TargetParallelism int threadCount,
          PageParserFactory parserFactory,
          @IgnoredUrls List<Pattern> ignoredUrls,
          @MaxDepth int maxDepth) {

    this.clock = clock;
    this.timeout = timeout;
    this.popularWordCount = popularWordCount;
    this.parserFactory = parserFactory;
    this.ignoredUrls = ignoredUrls;
    this.maxDepth = maxDepth;

    this.pool = new ForkJoinPool(
            Math.min(threadCount, getMaxParallelism()));
  }

  @Override
  public CrawlResult crawl(List<String> startingUrls) {

    Instant deadline = clock.instant().plus(timeout);

    Set<String> visitedUrls = ConcurrentHashMap.newKeySet();

    Multiset<String> wordCounts = ConcurrentHashMultiset.create();

    List<CrawlTask> tasks = startingUrls.stream()
            .map(url -> new CrawlTask(
                    url,
                    deadline,
                    0,
                    visitedUrls,
                    wordCounts))
            .collect(Collectors.toList());

    for (CrawlTask task : tasks) {
      pool.invoke(task);
    }

    Map<String, Integer> sortedWordCounts =
            wordCounts.entrySet()
                    .stream()
                    .sorted((a, b) -> {

                      int countCompare =
                              Integer.compare(b.getCount(), a.getCount());

                      if (countCompare != 0) {
                        return countCompare;
                      }

                      int lengthCompare =
                              Integer.compare(
                                      b.getElement().length(),
                                      a.getElement().length());

                      if (lengthCompare != 0) {
                        return lengthCompare;
                      }

                      return a.getElement().compareTo(b.getElement());
                    })
                    .limit(popularWordCount)
                    .collect(Collectors.toMap(
                            Multiset.Entry::getElement,
                            Multiset.Entry::getCount,
                            (a, b) -> a,
                            LinkedHashMap::new));

    return new CrawlResult.Builder()
            .setWordCounts(sortedWordCounts)
            .setUrlsVisited(visitedUrls.size())
            .build();
  }

  private class CrawlTask extends RecursiveAction {

    private final String url;
    private final Instant deadline;
    private final int depth;
    private final Set<String> visitedUrls;
    private final Multiset<String> wordCounts;

    CrawlTask(
            String url,
            Instant deadline,
            int depth,
            Set<String> visitedUrls,
            Multiset<String> wordCounts) {

      this.url = url;
      this.deadline = deadline;
      this.depth = depth;
      this.visitedUrls = visitedUrls;
      this.wordCounts = wordCounts;
    }

    @Override
    protected void compute() {

      if (depth >= maxDepth) {
        return;
      }

      if (clock.instant().isAfter(deadline)) {
        return;
      }

      for (Pattern pattern : ignoredUrls) {
        if (pattern.matcher(url).matches()) {
          return;
        }
      }

      if (!visitedUrls.add(url)) {
        return;
      }

      PageParser.Result result =
              parserFactory.get(url).parse();

      result.getWordCounts().forEach(
              (word, count) -> wordCounts.add(word, count));

      List<CrawlTask> subtasks =
              result.getLinks()
                      .stream()
                      .map(link -> new CrawlTask(
                              link,
                              deadline,
                              depth + 1,
                              visitedUrls,
                              wordCounts))
                      .collect(Collectors.toList());

      invokeAll(subtasks);
    }
  }

  @Override
  public int getMaxParallelism() {
    return Runtime.getRuntime().availableProcessors();
  }
}
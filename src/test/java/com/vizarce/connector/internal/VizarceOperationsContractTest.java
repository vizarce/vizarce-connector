package com.vizarce.connector.internal;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import com.vizarce.connector.internal.model.AnnotateStressResult;
import com.vizarce.connector.internal.model.ArtistDnaResult;
import com.vizarce.connector.internal.model.ComposeSongResult;
import com.vizarce.connector.internal.model.FillStructureTagsResult;
import com.vizarce.connector.internal.model.GenerateLyricsResult;
import com.vizarce.connector.internal.model.GenerateStructureResult;
import com.vizarce.connector.internal.model.InterpretedConceptResult;
import com.vizarce.connector.internal.model.RefineResult;
import com.vizarce.connector.internal.model.RegenerateSectionResult;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mule.runtime.extension.api.exception.ModuleException;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Contract tests: every operation is run against a local stub HttpServer (no live calls)
 * and we assert the exact path, the exact JSON body, and the response parsing.
 */
public class VizarceOperationsContractTest {

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private HttpServer server;
  private VizarceConnection connection;
  private final VizarceOperations ops = new VizarceOperations();

  private volatile String lastPath;
  private volatile String lastBody;
  private volatile String lastAuth;
  private volatile int requestCount;
  private volatile String nextResponse = "{}";

  @Before
  public void start() throws Exception {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", exchange -> {
      lastPath = exchange.getRequestURI().getPath();
      lastAuth = exchange.getRequestHeaders().getFirst("Authorization");
      lastBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
      requestCount++;
      byte[] out = nextResponse.getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "application/json");
      exchange.sendResponseHeaders(200, out.length);
      exchange.getResponseBody().write(out);
      exchange.close();
    });
    server.start();
    connection = new VizarceConnection("vzk_live_test", "http://127.0.0.1:" + server.getAddress().getPort());
  }

  @After
  public void stop() {
    server.stop(0);
  }

  private void assertRequest(String path, String expectedJson) throws Exception {
    assertEquals(path, lastPath);
    assertEquals("Bearer vzk_live_test", lastAuth);
    assertEquals(MAPPER.readTree(expectedJson), MAPPER.readTree(lastBody));
  }

  @Test
  public void composeSong() throws Exception {
    nextResponse = "{\"lyricsPrompt\":\"L\",\"stylePrompt\":\"S\",\"lyricsPromptLength\":1,"
        + "\"stylePromptLength\":2,\"lyricsOverLimit\":false,\"styleOverLimit\":true}";
    ComposeSongResult r = ops.composeSong(connection, "c", "g", "120", "Am", "v", "b", "uk", null, 5);
    assertRequest("/compose",
        "{\"concept\":\"c\",\"genreTag\":\"g\",\"bpm\":\"120\",\"musicalKey\":\"Am\","
            + "\"vocalTag\":\"v\",\"bassTag\":\"b\",\"language\":\"uk\"}");
    assertEquals("L", r.getLyricsPrompt());
    assertEquals("S", r.getStylePrompt());
    assertEquals(1, r.getLyricsPromptLength());
    assertEquals(2, r.getStylePromptLength());
    assertFalse(r.isLyricsOverLimit());
    assertTrue(r.isStyleOverLimit());
    assertNull(r.getLyricsWarnings());
    assertNull(r.getStylePromptVariants());
  }

  @Test
  public void composeSongParsesOptionalWarningsAndVariants() {
    nextResponse = "{\"lyricsPrompt\":\"L\",\"stylePrompt\":\"S\",\"lyricsWarnings\":[\"w1\",\"w2\"],"
        + "\"stylePromptVariants\":[\"v1\"],\"unknownField\":1}";
    ComposeSongResult r = ops.composeSong(connection, "c", "g", "120", "Am", null, null, null, null, 5);
    assertEquals(List.of("w1", "w2"), r.getLyricsWarnings());
    assertEquals(List.of("v1"), r.getStylePromptVariants());
  }

  @Test
  public void composeSongSendsStyleModeOnlyWhenSet() throws Exception {
    nextResponse = "{}";
    ops.composeSong(connection, "c", "g", "120", "Am", null, null, null, null, 5);
    assertRequest("/compose", "{\"concept\":\"c\",\"genreTag\":\"g\",\"bpm\":\"120\",\"musicalKey\":\"Am\"}");

    for (String mode : new String[] {"technical", "hybrid", "narrative"}) {
      ops.composeSong(connection, "c", "g", "120", "Am", null, null, null, mode, 5);
      assertRequest("/compose",
          "{\"concept\":\"c\",\"genreTag\":\"g\",\"bpm\":\"120\",\"musicalKey\":\"Am\",\"styleMode\":\""
              + mode + "\"}");
    }
  }

  @Test
  public void composeSongRejectsInvalidStyleModeWithoutCallingBackend() {
    try {
      ops.composeSong(connection, "c", "g", "120", "Am", null, null, null, "creative", 5);
      fail("expected a validation error");
    } catch (ModuleException e) {
      assertTrue(e.getMessage().contains("styleMode"));
    }
    assertEquals(0, requestCount);
  }

  @Test
  public void generateLyrics() throws Exception {
    nextResponse = "{\"lyrics\":\"la la\",\"length\":5}";
    GenerateLyricsResult r = ops.generateLyrics(connection, "c", "g", "uk", 5);
    assertRequest("/text-tools",
        "{\"action\":\"generate-lyrics\",\"concept\":\"c\",\"genreTag\":\"g\",\"language\":\"uk\"}");
    assertEquals("la la", r.getLyrics());
    assertEquals(5, r.getLength());
  }

  @Test
  public void generateLyricsOmitsLanguageWhenNotSet() throws Exception {
    nextResponse = "{\"lyrics\":\"x\",\"length\":1}";
    ops.generateLyrics(connection, "c", "g", null, 5);
    assertRequest("/text-tools", "{\"action\":\"generate-lyrics\",\"concept\":\"c\",\"genreTag\":\"g\"}");
    assertFalse(MAPPER.readTree(lastBody).has("language"));
  }

  @Test
  public void buildArtistDNA() throws Exception {
    nextResponse = "{\"vocal\":\"warm\",\"sound\":\"lush\",\"bpm\":96,\"genre\":\"pop\",\"cached\":true}";
    ArtistDnaResult r = ops.buildArtistDNA(connection, "Some Artist", 5);
    assertRequest("/artist-dna", "{\"artistName\":\"Some Artist\"}");
    assertEquals("warm", r.getVocal());
    assertEquals("lush", r.getSound());
    assertEquals(96, r.getBpm());
    assertEquals("pop", r.getGenre());
    assertTrue(r.isCached());
  }

  @Test
  public void buildArtistDNAWithoutOptionalFields() {
    nextResponse = "{\"vocal\":\"warm\",\"sound\":\"lush\"}";
    ArtistDnaResult r = ops.buildArtistDNA(connection, "A", 5);
    assertEquals(0, r.getBpm());
    assertNull(r.getGenre());
    assertFalse(r.isCached());
  }

  @Test
  public void regenerateSection() throws Exception {
    nextResponse = "{\"sectionText\":\"new section\"}";
    RegenerateSectionResult r = ops.regenerateSection(connection, "Verse 1", "full", "g", "v", "b", 5);
    assertRequest("/structure",
        "{\"action\":\"regenerate-section\",\"sectionName\":\"Verse 1\",\"fullLyricsPrompt\":\"full\","
            + "\"genreTag\":\"g\",\"vocalTag\":\"v\",\"bassTag\":\"b\"}");
    assertEquals("new section", r.getSectionText());
  }

  @Test
  public void generateStructure() throws Exception {
    nextResponse = "{\"sections\":[\"Intro\",\"Verse\"]}";
    GenerateStructureResult r = ops.generateStructure(connection, "c", List.of("Intro", "Verse", "Chorus"), 5);
    assertRequest("/structure",
        "{\"action\":\"from-concept\",\"concept\":\"c\",\"validSectionNames\":[\"Intro\",\"Verse\",\"Chorus\"]}");
    assertEquals(List.of("Intro", "Verse"), r.getSections());
  }

  @Test
  public void fillStructureTags() throws Exception {
    nextResponse = "{\"tags\":[\"t1\",\"t2\"]}";
    FillStructureTagsResult r = ops.fillStructureTags(connection, List.of("Intro", "Verse"), "g", "100",
        "v", "b", "dv", "ds", 5);
    assertRequest("/structure",
        "{\"action\":\"generate-tags\",\"sections\":[\"Intro\",\"Verse\"],\"genre\":\"g\",\"bpm\":\"100\","
            + "\"vocalTag\":\"v\",\"bassTag\":\"b\",\"dnaVocalTag\":\"dv\",\"dnaSoundTag\":\"ds\"}");
    assertEquals(List.of("t1", "t2"), r.getTags());
  }

  @Test
  public void refineText() throws Exception {
    nextResponse = "{\"revisedText\":\"better\"}";
    RefineResult r = ops.refineText(connection, "t", "make it better", "lyrics", 5);
    assertRequest("/text-tools",
        "{\"action\":\"refine\",\"text\":\"t\",\"instruction\":\"make it better\",\"kind\":\"lyrics\"}");
    assertEquals("better", r.getRevisedText());
  }

  @Test
  public void annotateStress() throws Exception {
    nextResponse = "{\"accentedLyrics\":\"сло´во\"}";
    AnnotateStressResult r = ops.annotateStress(connection, "слово", 5);
    assertRequest("/text-tools", "{\"action\":\"annotate-stress\",\"lyricsPrompt\":\"слово\"}");
    assertEquals("сло´во", r.getAccentedLyrics());
  }

  @Test
  public void quickGenerate() throws Exception {
    nextResponse = "{\"concept\":\"c\",\"genreTag\":\"g\",\"bpm\":\"128\",\"musicalKey\":\"C minor\","
        + "\"vocalPresetId\":\"vp1\",\"bassPresetId\":\"bp1\",\"title\":\"T\",\"language\":\"uk\"}";
    InterpretedConceptResult r = ops.quickGenerate(connection, "a sad song about rain", 5);
    assertRequest("/interpret-quick-concept", "{\"description\":\"a sad song about rain\"}");
    assertEquals("c", r.getConcept());
    assertEquals("g", r.getGenreTag());
    assertEquals("128", r.getBpm());
    assertEquals("C minor", r.getMusicalKey());
    assertEquals("vp1", r.getVocalPresetId());
    assertEquals("bp1", r.getBassPresetId());
    assertEquals("T", r.getTitle());
    assertEquals("uk", r.getLanguage());
  }

  @Test
  public void quickGenerateAllowsNullTitleLanguageAndNumericBpm() {
    nextResponse = "{\"concept\":\"c\",\"genreTag\":\"g\",\"bpm\":128,\"musicalKey\":\"Am\","
        + "\"vocalPresetId\":\"vp\",\"bassPresetId\":\"bp\",\"title\":null,\"extra\":true}";
    InterpretedConceptResult r = ops.quickGenerate(connection, "d", 5);
    assertEquals("128", r.getBpm());
    assertNull(r.getTitle());
    assertNull(r.getLanguage());
  }

  @Test
  public void generateCongratulationSongSendsBriefAndGreetingFlag() throws Exception {
    nextResponse = "{\"concept\":\"c\",\"genreTag\":\"g\",\"bpm\":\"100\",\"musicalKey\":\"G\","
        + "\"vocalPresetId\":\"vp\",\"bassPresetId\":\"bp\"}";
    InterpretedConceptResult r = ops.generateCongratulationSong(connection, "Оля", "День народження",
        "подруга", "добра", "мама", "поїздка", "щастя", 5);
    JsonNode body = MAPPER.readTree(lastBody);
    assertEquals("/interpret-quick-concept", lastPath);
    assertEquals(2, body.size());
    assertTrue(body.get("isGreetingSong").asBoolean());
    assertEquals("Ім'я: Оля\nПривід: День народження\nСтосунок автора: подруга\nРиси характеру: добра\n"
        + "Близькі люди: мама\nСпогади/події: поїздка\nПобажання: щастя", body.get("description").asText());
    assertEquals("vp", r.getVocalPresetId());
  }

  @Test
  public void greetingBriefSkipsEmptyFieldsAndKeepsOrder() {
    assertEquals("Ім'я: Оля\nПривід: Весілля",
        VizarceOperations.buildGreetingBrief("Оля", "Весілля", null, "", "   ", null, null));
    assertEquals("Ім'я: Оля\nПривід: Весілля\nПобажання: любові",
        VizarceOperations.buildGreetingBrief("Оля", "Весілля", null, null, null, null, "любові"));
    assertEquals("Привід: Ювілей\nРиси характеру: щедрий\nСпогади/події: риболовля",
        VizarceOperations.buildGreetingBrief(null, "Ювілей", null, "щедрий", null, "риболовля", null));
  }
}

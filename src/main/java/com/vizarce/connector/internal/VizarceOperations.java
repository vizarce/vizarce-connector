package com.vizarce.connector.internal;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vizarce.connector.internal.error.VizarceErrorTypeProvider;
import com.vizarce.connector.internal.error.VizarceErrors;
import com.vizarce.connector.internal.model.AnnotateStressResult;
import com.vizarce.connector.internal.model.ArtistDnaResult;
import com.vizarce.connector.internal.model.ComposeSongResult;
import com.vizarce.connector.internal.model.FillStructureTagsResult;
import com.vizarce.connector.internal.model.GenerateLyricsResult;
import com.vizarce.connector.internal.model.GenerateStructureResult;
import com.vizarce.connector.internal.model.InterpretedConceptResult;
import com.vizarce.connector.internal.model.RefineResult;
import com.vizarce.connector.internal.model.RegenerateSectionResult;

import org.mule.runtime.extension.api.annotation.error.Throws;
import org.mule.runtime.extension.api.annotation.param.Connection;
import org.mule.runtime.extension.api.annotation.param.Optional;
import org.mule.runtime.extension.api.annotation.param.display.DisplayName;
import org.mule.runtime.extension.api.annotation.param.display.Summary;

import java.net.http.HttpTimeoutException;
import java.util.List;
import java.util.Map;

/**
 * The ten operations this connector exposes. Each is a thin wrapper: build the JSON
 * request body, POST it via the shared {@link VizarceConnection}, and deserialize the
 * typed result — the actual AI generation logic lives entirely in VIZARCE's backend,
 * this connector's job is purely transport + typed mapping + error translation.
 */
public class VizarceOperations {

  private static final java.util.Set<String> VALID_STYLE_MODES =
      java.util.Set.of("technical", "hybrid", "narrative");

  private final ObjectMapper objectMapper = new ObjectMapper();

  /**
   * Runs a full Master Prompt compose — VIZARCE's main generation call, producing both
   * a lyrics-prompt and a style-prompt for the given concept/genre/structure. This is
   * the slowest operation (VIZARCE's own docs note it chains several sequential AI
   * calls internally), so the default timeout is generous — 300 seconds, matching
   * VIZARCE's own serverless function's configured maxDuration.
   */
  @Throws(VizarceErrorTypeProvider.class)
  @Summary("Compose a full song prompt (lyrics + style) from a concept, genre, BPM, and optional structure/vocal/bass context. "
      + "Optional styleMode: technical, hybrid or narrative; technical does not call the model for Style (cheaper).")
  public ComposeSongResult composeSong(@Connection VizarceConnection connection,
                                        String concept,
                                        String genreTag,
                                        String bpm,
                                        String musicalKey,
                                        @Optional String vocalTag,
                                        @Optional String bassTag,
                                        @Optional String language,
                                        @Optional String styleMode,
                                        @Optional(defaultValue = "300") int timeoutSeconds) {
    if (styleMode != null && !VALID_STYLE_MODES.contains(styleMode)) {
      throw VizarceErrors.apiError("Invalid styleMode '" + styleMode
          + "': must be one of technical, hybrid, narrative.",
          new IllegalArgumentException("styleMode=" + styleMode));
    }
    Map<String, Object> body = new java.util.HashMap<>();
    body.put("concept", concept);
    body.put("genreTag", genreTag);
    body.put("bpm", bpm);
    body.put("musicalKey", musicalKey);
    if (vocalTag != null) body.put("vocalTag", vocalTag);
    if (bassTag != null) body.put("bassTag", bassTag);
    if (language != null) body.put("language", language);
    if (styleMode != null) body.put("styleMode", styleMode);

    return execute(connection, "/compose", body, timeoutSeconds, ComposeSongResult.class);
  }

  /**
   * Runs VIZARCE's standalone Lyrics Generator — a lighter-weight call than
   * {@link #composeSong} for when only lyrics (no style-prompt) are needed. Calls
   * VIZARCE's consolidated {@code /text-tools} endpoint with
   * {@code action: "generate-lyrics"}.
   */
  @Throws(VizarceErrorTypeProvider.class)
  @Summary("Generate standalone lyrics from a concept and genre, without a full style-prompt compose.")
  public GenerateLyricsResult generateLyrics(@Connection VizarceConnection connection,
                                              String concept,
                                              String genreTag,
                                              @Optional String language,
                                              @Optional(defaultValue = "60") int timeoutSeconds) {
    Map<String, Object> body = new java.util.HashMap<>();
    body.put("action", "generate-lyrics");
    body.put("concept", concept);
    body.put("genreTag", genreTag);
    if (language != null) body.put("language", language);

    return execute(connection, "/text-tools", body, timeoutSeconds, GenerateLyricsResult.class);
  }

  /**
   * Builds a descriptive-only Vocal DNA / Sound DNA pair for a custom artist name.
   * The artist's real name is stripped from the descriptors server-side before this
   * connector ever receives the response (VIZARCE's stripArtistName() safeguard).
   */
  @Throws(VizarceErrorTypeProvider.class)
  @Summary("Generate a descriptive (name-free) Vocal DNA / Sound DNA pair for a custom artist reference.")
  public ArtistDnaResult buildArtistDNA(@Connection VizarceConnection connection,
                                         String artistName,
                                         @Optional(defaultValue = "30") int timeoutSeconds) {
    Map<String, Object> body = Map.of("artistName", artistName);
    return execute(connection, "/artist-dna", body, timeoutSeconds, ArtistDnaResult.class);
  }

  /**
   * Regenerates a single named section of an already-composed lyrics-prompt in place,
   * given the full current lyrics-prompt as context. Calls VIZARCE's consolidated
   * {@code /structure} endpoint with {@code action: "regenerate-section"}.
   */
  @Throws(VizarceErrorTypeProvider.class)
  @Summary("Regenerate one named section of an existing lyrics-prompt, using the full prompt as context.")
  public RegenerateSectionResult regenerateSection(@Connection VizarceConnection connection,
                                                     String sectionName,
                                                     String fullLyricsPrompt,
                                                     String genreTag,
                                                     @Optional String vocalTag,
                                                     @Optional String bassTag,
                                                     @Optional(defaultValue = "60") int timeoutSeconds) {
    Map<String, Object> body = new java.util.HashMap<>();
    body.put("action", "regenerate-section");
    body.put("sectionName", sectionName);
    body.put("fullLyricsPrompt", fullLyricsPrompt);
    body.put("genreTag", genreTag);
    if (vocalTag != null) body.put("vocalTag", vocalTag);
    if (bassTag != null) body.put("bassTag", bassTag);

    return execute(connection, "/structure", body, timeoutSeconds, RegenerateSectionResult.class);
  }

  /**
   * Given a free-text style/genre description, asks VIZARCE's AI to choose an ordered
   * sequence of section names from its full section taxonomy — the caller must supply
   * that valid-names list (VIZARCE keeps it as the frontend's single source of truth,
   * not duplicated server-side), matching how VIZARCE's own web UI calls this endpoint.
   * Calls VIZARCE's consolidated {@code /structure} endpoint with
   * {@code action: "from-concept"}.
   */
  @Throws(VizarceErrorTypeProvider.class)
  @Summary("Generate a full song structure (ordered section names) from a free-text style/genre description.")
  public GenerateStructureResult generateStructure(@Connection VizarceConnection connection,
                                                     String concept,
                                                     List<String> validSectionNames,
                                                     @Optional(defaultValue = "45") int timeoutSeconds) {
    Map<String, Object> body = Map.of("action", "from-concept",
        "concept", concept, "validSectionNames", validSectionNames);
    return execute(connection, "/structure", body, timeoutSeconds, GenerateStructureResult.class);
  }

  /**
   * Fills in one tag-prompt per section for an already-fixed, ordered section list —
   * distinct from {@link #generateStructure}, which instead chooses the section names
   * themselves from a free-text concept. Empty/omitted {@code vocalTag}/{@code bassTag}
   * are legitimate states (instrumental track / no active bass layers respectively),
   * not missing parameters — VIZARCE's own backend treats them that way, not as
   * validation errors. Calls VIZARCE's consolidated {@code /structure} endpoint with
   * {@code action: "generate-tags"}.
   */
  @Throws(VizarceErrorTypeProvider.class)
  @Summary("Generate one tag-prompt per section of an already-fixed, ordered section list, given genre/BPM/vocal/bass/DNA context.")
  public FillStructureTagsResult fillStructureTags(@Connection VizarceConnection connection,
                                                     List<String> sections,
                                                     String genre,
                                                     String bpm,
                                                     @Optional String vocalTag,
                                                     @Optional String bassTag,
                                                     @Optional String dnaVocalTag,
                                                     @Optional String dnaSoundTag,
                                                     @Optional(defaultValue = "60") int timeoutSeconds) {
    Map<String, Object> body = new java.util.HashMap<>();
    body.put("action", "generate-tags");
    body.put("sections", sections);
    body.put("genre", genre);
    body.put("bpm", bpm);
    if (vocalTag != null) body.put("vocalTag", vocalTag);
    if (bassTag != null) body.put("bassTag", bassTag);
    if (dnaVocalTag != null) body.put("dnaVocalTag", dnaVocalTag);
    if (dnaSoundTag != null) body.put("dnaSoundTag", dnaSoundTag);

    return execute(connection, "/structure", body, timeoutSeconds, FillStructureTagsResult.class);
  }

  /**
   * Applies one free-text instruction to revise an existing lyrics-prompt or
   * style-prompt, preserving everything else unchanged. {@code kind} must be either
   * {@code "lyrics"} or {@code "style"} — for {@code "lyrics"}, VIZARCE runs a
   * structural safety-net that compares tag-prompt line count and section-header
   * count before and after the revision, and discards the edit with a 422 if the
   * song's structure changed; that 422 surfaces through this connector as a plain
   * {@code VIZARCE:API_ERROR}, like any other non-2xx response — no special-casing
   * needed given the existing error model already covers it. Calls VIZARCE's
   * consolidated {@code /text-tools} endpoint with {@code action: "refine"}.
   */
  @Throws(VizarceErrorTypeProvider.class)
  @Summary("Revise an existing lyrics-prompt or style-prompt with a free-text instruction. kind must be \"lyrics\" or \"style\".")
  public RefineResult refineText(@Connection VizarceConnection connection,
                                   String text,
                                   String instruction,
                                   String kind,
                                   @Optional(defaultValue = "300") int timeoutSeconds) {
    Map<String, Object> body = Map.of("action", "refine",
        "text", text, "instruction", instruction, "kind", kind);
    return execute(connection, "/text-tools", body, timeoutSeconds, RefineResult.class);
  }

  /**
   * Inserts Ukrainian stress-accent marks (´) into a lyrics-prompt, for every word
   * whose stress placement could plausibly be ambiguous or commonly mispronounced.
   * [Bracketed] tag-prompt directive lines and English text are left untouched.
   * Calls VIZARCE's consolidated {@code /text-tools} endpoint with
   * {@code action: "annotate-stress"}.
   */
  @Throws(VizarceErrorTypeProvider.class)
  @Summary("Insert Ukrainian stress-accent marks into a lyrics-prompt, leaving tag-prompt directives and English text untouched.")
  public AnnotateStressResult annotateStress(@Connection VizarceConnection connection,
                                               String lyricsPrompt,
                                               @Optional(defaultValue = "60") int timeoutSeconds) {
    Map<String, Object> body = Map.of("action", "annotate-stress", "lyricsPrompt", lyricsPrompt);
    return execute(connection, "/text-tools", body, timeoutSeconds, AnnotateStressResult.class);
  }

  /**
   * Stage 1 of the quick flow: turns a free-text description into generation parameters.
   * Calls {@code POST /interpret-quick-concept}.
   */
  @Throws(VizarceErrorTypeProvider.class)
  @DisplayName("Quick Generate")
  @Summary("Interpret a free-text description into generation parameters (concept, genre, BPM, key, vocal/bass preset IDs, title, language). "
      + "Returns preset IDs, not tag text, and is stage 1: pass the result on to Compose Song.")
  public InterpretedConceptResult quickGenerate(@Connection VizarceConnection connection,
                                                 String description,
                                                 @Optional(defaultValue = "40") int timeoutSeconds) {
    Map<String, Object> body = Map.of("description", description);
    return execute(connection, "/interpret-quick-concept", body, timeoutSeconds, InterpretedConceptResult.class);
  }

  /**
   * Builds a greeting brief from the given fields (same format as the frontend's
   * buildGreetingConcept) and interprets it like {@link #quickGenerate}, flagged as a
   * greeting song. Calls {@code POST /interpret-quick-concept}.
   */
  @Throws(VizarceErrorTypeProvider.class)
  @DisplayName("Generate Congratulation Song")
  @Summary("Build a congratulation brief from name, occasion and optional details, and interpret it into generation parameters (preset IDs, not tag text). "
      + "Stage 1: pass the result on to Compose Song.")
  public InterpretedConceptResult generateCongratulationSong(@Connection VizarceConnection connection,
                                                              String name,
                                                              String occasion,
                                                              @Optional String relationship,
                                                              @Optional String traits,
                                                              @Optional String people,
                                                              @Optional String memories,
                                                              @Optional String wishes,
                                                              @Optional(defaultValue = "40") int timeoutSeconds) {
    Map<String, Object> body = new java.util.HashMap<>();
    body.put("description", buildGreetingBrief(name, occasion, relationship, traits, people, memories, wishes));
    body.put("isGreetingSong", true);
    return execute(connection, "/interpret-quick-concept", body, timeoutSeconds, InterpretedConceptResult.class);
  }

  /** "Label: value" lines joined by newline; null/blank fields are skipped. */
  static String buildGreetingBrief(String name, String occasion, String relationship,
                                   String traits, String people, String memories, String wishes) {
    String[][] fields = {
        {"Ім'я", name}, {"Привід", occasion}, {"Стосунок автора", relationship},
        {"Риси характеру", traits}, {"Близькі люди", people},
        {"Спогади/події", memories}, {"Побажання", wishes}};
    List<String> lines = new java.util.ArrayList<>();
    for (String[] f : fields) {
      if (f[1] != null && !f[1].trim().isEmpty()) lines.add(f[0] + ": " + f[1].trim());
    }
    return String.join("\n", lines);
  }

  // ---------------------------------------------------------------------------------
  // Shared execute + error-translation logic — kept in one place so all ten
  // operations handle connectivity/rate-limiting/API/parse errors identically.
  // ---------------------------------------------------------------------------------

  private <T> T execute(VizarceConnection connection, String path, Map<String, Object> body,
                         int timeoutSeconds, Class<T> resultType) {
    String requestJson;
    try {
      requestJson = objectMapper.writeValueAsString(body);
    } catch (Exception e) {
      throw VizarceErrors.invalidResponse("Failed to serialize request body for " + path, e);
    }

    String responseJson;
    try {
      responseJson = connection.post(path, requestJson, timeoutSeconds);
    } catch (VizarceApiException e) {
      if (e.getStatusCode() == 429) {
        throw VizarceErrors.rateLimited(
            "VIZARCE rate limit hit calling " + path + " — retry with backoff.", e);
      }
      throw VizarceErrors.apiError("VIZARCE API call to " + path + " failed", e);
    } catch (HttpTimeoutException e) {
      throw VizarceErrors.connectivity("Timed out calling VIZARCE " + path
          + " after " + timeoutSeconds + "s", e);
    } catch (Exception e) {
      throw VizarceErrors.connectivity("Could not reach VIZARCE API at " + path, e);
    }

    try {
      return objectMapper.readValue(responseJson, resultType);
    } catch (Exception e) {
      throw VizarceErrors.invalidResponse(
          "VIZARCE " + path + " returned a 2xx response that did not match the expected shape", e);
    }
  }
}

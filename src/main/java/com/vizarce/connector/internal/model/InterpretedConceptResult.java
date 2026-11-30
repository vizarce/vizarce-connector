package com.vizarce.connector.internal.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Mirrors /api/interpret-quick-concept's response: the generation parameters VIZARCE
 * derived from a free-text description. {@code vocalPresetId} and {@code bassPresetId}
 * are preset identifiers, not tag text. {@code bpm} is kept as a string so it can be
 * passed straight into Compose Song. {@code title} and {@code language} may be null.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class InterpretedConceptResult {

  @JsonProperty("concept")
  private String concept;

  @JsonProperty("genreTag")
  private String genreTag;

  @JsonProperty("bpm")
  private String bpm;

  @JsonProperty("musicalKey")
  private String musicalKey;

  @JsonProperty("vocalPresetId")
  private String vocalPresetId;

  @JsonProperty("bassPresetId")
  private String bassPresetId;

  @JsonProperty("title")
  private String title;

  @JsonProperty("language")
  private String language;

  public String getConcept() { return concept; }
  public void setConcept(String concept) { this.concept = concept; }

  public String getGenreTag() { return genreTag; }
  public void setGenreTag(String genreTag) { this.genreTag = genreTag; }

  public String getBpm() { return bpm; }
  public void setBpm(String bpm) { this.bpm = bpm; }

  public String getMusicalKey() { return musicalKey; }
  public void setMusicalKey(String musicalKey) { this.musicalKey = musicalKey; }

  public String getVocalPresetId() { return vocalPresetId; }
  public void setVocalPresetId(String vocalPresetId) { this.vocalPresetId = vocalPresetId; }

  public String getBassPresetId() { return bassPresetId; }
  public void setBassPresetId(String bassPresetId) { this.bassPresetId = bassPresetId; }

  public String getTitle() { return title; }
  public void setTitle(String title) { this.title = title; }

  public String getLanguage() { return language; }
  public void setLanguage(String language) { this.language = language; }
}

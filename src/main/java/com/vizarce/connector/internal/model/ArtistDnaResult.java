package com.vizarce.connector.internal.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Mirrors /api/artist-dna's response — a descriptive-only Vocal DNA / Sound DNA pair,
 * with the artist's real name already stripped server-side (stripArtistName()) before
 * this connector ever sees the payload.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ArtistDnaResult {

  @JsonProperty("vocal")
  private String vocal;

  @JsonProperty("sound")
  private String sound;

  /** Optional: absent in older backend responses (then 0). */
  @JsonProperty("bpm")
  private int bpm;

  /** Optional: absent in older backend responses (then null). */
  @JsonProperty("genre")
  private String genre;

  /** Optional: true when the backend served the DNA from its cache. */
  @JsonProperty("cached")
  private boolean cached;

  public int getBpm() {
    return bpm;
  }

  public void setBpm(int bpm) {
    this.bpm = bpm;
  }

  public String getGenre() {
    return genre;
  }

  public void setGenre(String genre) {
    this.genre = genre;
  }

  public boolean isCached() {
    return cached;
  }

  public void setCached(boolean cached) {
    this.cached = cached;
  }

  public String getVocal() {
    return vocal;
  }

  public void setVocal(String vocal) {
    this.vocal = vocal;
  }

  public String getSound() {
    return sound;
  }

  public void setSound(String sound) {
    this.sound = sound;
  }
}

package com.example.menu.model;

import java.util.List;
import java.util.Map;

public record Decision(String scenario, String recipe, String guest, Outcome outcome,
                       Map<String, Assessment> requirements) {
  public enum Outcome {SUITABLE, UNSUITABLE, UNKNOWN}

  public record Assessment(Outcome outcome, List<String> evidence, List<String> caveats) {
  }
}

package com.yugao.dto.play;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** round 是写的时候看到的那一轮，刚好换轮就不会接错地方 */
public record PassageDTO(int round, @NotBlank @Size(max = 300) String content) {}

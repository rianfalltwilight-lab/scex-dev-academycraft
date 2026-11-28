package com.mohistmc.academy.entity;

/**
 * Marks entities that only carry a skill's presentation. They are neither projectiles nor targets:
 * Vector Deviation/Reflection spawn some of them as cues, so touching one would chain forever.
 */
public interface PresentationEntity {}

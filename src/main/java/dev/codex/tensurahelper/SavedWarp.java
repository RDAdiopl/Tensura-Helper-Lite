package dev.codex.tensurahelper;

/** Client-local saved coordinates used by the Warps screen. */
public record SavedWarp(String name, double x, double y, double z, String dimension) {}

package com.macuguita.npcasm;

/**
 * A constant only the host understands: it is decoded into a object of the host's once, when the module is loaded.
 */
public record HostConstant(String type, String payload) {}

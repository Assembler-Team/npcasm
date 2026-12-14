package com.macuguita.npcasm;

/**
 * The instructions that programs sharing it may still run, so that many of them together cannot stall the server.
 * A program that finds it used up pauses and goes on after the next {@link #refill}. Not thread safe.
 */
public final class TickBudget {
    private int left;

    public TickBudget(int instructions) {
        this.left = instructions;
    }

    public void refill(int instructions) {
        left = instructions;
    }

    boolean take() {
        if (left <= 0) {
            return false;
        }
        left--;
        return true;
    }
}

package me.whereareiam.attache.type;

import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VerbosityModeTest {
	@Test
	void aMode_IsFoundByItsWordInAnyCase() {
		assertEquals(Optional.of(VerbosityMode.SUMMARY), VerbosityMode.of(" Summary "));
		assertEquals(Optional.of(VerbosityMode.QUIET), VerbosityMode.of("quiet"));
	}

	@Test
	void aWordOfNoMode_FindsNone() {
		assertEquals(Optional.empty(), VerbosityMode.of("loud"));
	}
}

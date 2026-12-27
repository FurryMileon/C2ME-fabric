/*
 * SPDX-License-Identifier: LGPL-3.0-only
 *
 * This file is a part of Concurrent Chunk Management Engine,
 * a mod designed to improve the chunk performance of Minecraft.
 *
 * Copyright (c) 2021-2026 ishland
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation, version 3 only.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.ishland.c2me.base.common.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The mixins of the test config are applied by the loader, so these see what a foreign mod would leave behind. */
class WorldgenMixinsTest {
    private static final Class<?> TARGET = ObservedTarget.class;

    @Test
    void exactlyTheChangedMethodsAreReported() {
        new ObservedTarget().injected();
        for (String name : Arrays.asList("overwritten", "replaced", "injected", "bare", "wildOne", "wildTwo",
                "wrapped", "returned", "calls", "withLambda", "light", "<init>")) {
            assertFalse(WorldgenMixins.unmodified(TARGET, name), name);
        }
    }

    @Test
    void wrappersLeaveTheBodyAlone() {
        for (String name : Arrays.asList("wrapped", "wrappedTwice", "wrappedAroundHelper", "untouched")) {
            assertTrue(WorldgenMixins.onlyWrapped(TARGET, name), name);
        }
        for (String name : Arrays.asList("wrapped", "wrappedTwice", "wrappedAroundHelper")) {
            assertFalse(WorldgenMixins.unmodified(TARGET, name), name);
        }
    }

    @Test
    void acceptingOneWrapperDoesNotHideAnotherOnTheSameMethod() {
        String known = "com.ishland.c2me.base.testmixin.ForeignChanges";
        assertTrue(WorldgenMixins.unmodifiedExcept(known::equals, TARGET, "wrapped"));
        assertFalse(WorldgenMixins.unmodifiedExcept(known::equals, TARGET, "wrappedTwice"));
        assertFalse(WorldgenMixins.unmodifiedExcept(known::equals, TARGET, "wrapped", "wrappedTwice"));
        assertFalse(WorldgenMixins.unmodified(TARGET, "wrapped"));
    }

    @Test
    void codeInsideABodyIsSeenThroughAWrapper() {
        new ObservedTarget().wrappedAndInjected();
        for (String name : Arrays.asList("wrappedAndInjected", "injected", "returned", "calls", "overwritten",
                "replaced", "withLambda")) {
            assertFalse(WorldgenMixins.onlyWrapped(TARGET, name), name);
        }
    }

    @Test
    void accessorsAddedMethodsAndTheirCallersChangeNothing() {
        assertTrue(WorldgenMixins.unmodified(TARGET, "untouched", "callsUntouched", "inheritedUntouched", "hashCode"));
    }

    @Test
    void changesOfInheritedMethodsCountForTheSubclass() {
        assertFalse(WorldgenMixins.unmodified(TARGET, "inherited"));
        assertTrue(WorldgenMixins.unmodified(TARGET, "inheritedUntouched"));
    }

    @Test
    void aClassWithAChangeIsModifiedAsAWholeUnlessTheMixinIsTrusted() {
        assertFalse(WorldgenMixins.unmodified(TARGET));
        assertTrue(WorldgenMixins.unmodifiedExcept(name -> name.startsWith("com.ishland.c2me.base.testmixin."), TARGET));
    }
}

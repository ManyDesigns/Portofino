/*
 * Copyright (C) 2005-2025 ManyDesigns srl.  All rights reserved.
 * http://www.manydesigns.com/
 *
 * This is free software; you can redistribute it and/or modify it
 * under the terms of the GNU Lesser General Public License as
 * published by the Free Software Foundation; either version 3 of
 * the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this software; if not, write to the Free
 * Software Foundation, Inc., 51 Franklin St, Fifth Floor, Boston, MA
 * 02110-1301 USA, or see the FSF site: http://www.fsf.org.
 */

package com.manydesigns.elements.util;

import org.testng.annotations.Test;

import java.util.HashSet;
import java.util.Set;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class RandomUtilTest {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    @Test
    public void testRandomIdFormat() {
        assertEquals(RandomUtil.createRandomId().length(), RandomUtil.RANDOM_CODE_LENGTH);
        assertEquals(RandomUtil.createRandomId(10).length(), 10);
        assertEquals(RandomUtil.createRandomId(0), "");
        assertTrue(RandomUtil.createRandomId(1000).matches("[a-z0-9]{1000}"));
    }

    @Test
    public void testRandomIdsAreUnique() {
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < 10000; i++) {
            assertTrue(ids.add(RandomUtil.createRandomId(20)));
        }
    }
}

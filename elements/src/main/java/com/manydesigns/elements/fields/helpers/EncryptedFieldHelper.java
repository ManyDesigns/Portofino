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

package com.manydesigns.elements.fields.helpers;

import com.manydesigns.elements.Mode;
import com.manydesigns.elements.annotations.Encrypted;
import com.manydesigns.elements.fields.Field;
import com.manydesigns.elements.fields.EncryptedField;
import com.manydesigns.elements.fields.search.EncryptedTextSearchField;
import com.manydesigns.elements.fields.search.SearchField;
import com.manydesigns.elements.fields.search.TextMatchMode;
import com.manydesigns.elements.fields.search.TextSearchField;
import com.manydesigns.elements.reflection.ClassAccessor;
import com.manydesigns.elements.reflection.PropertyAccessor;

/*
 * @author Emanuele Poggi     - emanuele.poggi@manydesigns.com
 */
public class EncryptedFieldHelper implements FieldHelper {
    public static final String copyright =
            "Copyright (C) 2005-2025 ManyDesigns srl";

    public Field tryToInstantiateField(ClassAccessor classAccessor,
                                       PropertyAccessor propertyAccessor,
                                       Mode mode,
                                       String prefix) {

        Encrypted encrypted = propertyAccessor.getAnnotation(Encrypted.class);
        if (encrypted != null &&
                String.class.isAssignableFrom(propertyAccessor.getType())) {
            EncryptedField field = new EncryptedField(propertyAccessor, mode, prefix, encrypted.value());
            return field;
        }

        return null;
    }

    public SearchField tryToInstantiateSearchField(ClassAccessor classAccessor,
                                                   PropertyAccessor propertyAccessor,
                                                   String prefix) {
        Encrypted encrypted = propertyAccessor.getAnnotation(Encrypted.class);
        if (encrypted != null  && String.class.isAssignableFrom(propertyAccessor.getType())) {
            EncryptedTextSearchField textSearchField =
                    new EncryptedTextSearchField(propertyAccessor, prefix,encrypted.value());
            if (textSearchField.getEncrypter() == null || !textSearchField.getEncrypter().isSearchable()) {
                //Values encrypted with a random IV can't be searched
                return null;
            }
            textSearchField.setShowMatchMode(false);
            textSearchField.setMatchMode(TextMatchMode.EQUALS);
            return textSearchField;
        }
        return null;
    }
}

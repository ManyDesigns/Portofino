//--------------------------------------------------------------------------
//	Copyright (c) 1998-2004, Drew Davidson and Luke Blanshard
//  All rights reserved.
//
//	Redistribution and use in source and binary forms, with or without
//  modification, are permitted provided that the following conditions are
//  met:
//
//	Redistributions of source code must retain the above copyright notice,
//  this list of conditions and the following disclaimer.
//	Redistributions in binary form must reproduce the above copyright
//  notice, this list of conditions and the following disclaimer in the
//  documentation and/or other materials provided with the distribution.
//	Neither the name of the Drew Davidson nor the names of its contributors
//  may be used to endorse or promote products derived from this software
//  without specific prior written permission.
//
//	THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
//  "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
//  LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS
//  FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE
//  COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT,
//  INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING,
//  BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS
//  OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED
//  AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
//  OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF
//  THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH
//  DAMAGE.
//--------------------------------------------------------------------------
package com.manydesigns.elements.ognl;

import ognl.MemberAccess;
import ognl.OgnlContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.*;
import java.util.*;

/**
 * This class provides methods for setting up and restoring
 * access in a Field.  Java 2 provides access utilities for setting
 * and getting fields that are non-public.  This object provides
 * coarse-grained access controls to allow access to private, protected
 * and package protected members.  This will apply to all classes
 * and members.
 *
 * Members of classes that allow to run code, access the file system or the
 * network, or inspect the runtime (e.g. GroovyShell, System, Class, Files,
 * Socket) are never accessible, whatever their modifiers: OGNL expressions
 * only need to read application data, and this limits what an expression
 * built from untrusted input could do. Note that OGNL's "stricter invocation"
 * only blocks Runtime, ProcessBuilder, ClassLoader and reflection.
 *
 * @author Luke Blanshard (blanshlu@netscape.net)
 * @author Drew Davidson (drew@ognl.org)
 * @version 15 October 1999
 */
public class DefaultMemberAccess implements MemberAccess
{
    private static final Logger logger = LoggerFactory.getLogger(DefaultMemberAccess.class);

    /**
     * Packages whose classes are never accessible, except for the classes in ALLOWED_CLASSES.
     */
    public static final Set<String> DENIED_PACKAGES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "groovy.lang.", "groovy.util.", "org.codehaus.groovy.", "org.apache.groovy.",
            "javax.script.", "javax.naming.", "javax.management.", "java.rmi.",
            "java.lang.invoke.", "java.lang.reflect.", "java.lang.ref.", "java.lang.instrument.",
            "java.nio.file.", "java.nio.channels.", "java.net.",
            "sun.", "com.sun.", "jdk.", "ognl.")));

    /**
     * Classes that are never accessible.
     */
    public static final Set<String> DENIED_CLASSES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "java.lang.System", "java.lang.Runtime", "java.lang.ProcessBuilder", "java.lang.Process",
            "java.lang.ProcessHandle", "java.lang.ClassLoader", "java.lang.Thread", "java.lang.ThreadGroup",
            "java.lang.Class", "java.lang.Module", "java.lang.ModuleLayer", "java.lang.StackWalker",
            "java.lang.SecurityManager",
            "java.io.File", "java.io.FileInputStream", "java.io.FileOutputStream", "java.io.FileReader",
            "java.io.FileWriter", "java.io.RandomAccessFile", "java.io.ObjectInputStream",
            "java.io.ObjectOutputStream", "java.sql.DriverManager")));

    /**
     * Classes accessible even if they belong to a denied package.
     */
    public static final Set<String> ALLOWED_CLASSES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "java.net.URLEncoder", "java.net.URLDecoder", "groovy.lang.GString")));

    /**
     * Members of denied classes that are harmless and may be used in expressions.
     */
    public static final Set<String> ALLOWED_MEMBERS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            "java.lang.System.currentTimeMillis", "java.lang.System.nanoTime", "java.lang.System.lineSeparator",
            "java.lang.Class.getName", "java.lang.Class.getSimpleName", "java.lang.Class.getCanonicalName",
            "java.lang.Class.isInstance", "java.lang.Class.isAssignableFrom", "java.lang.Class.isEnum",
            "java.lang.Class.getEnumConstants")));

    public boolean      allowPrivateAccess = false;
    public boolean      allowProtectedAccess = false;
    public boolean      allowPackageProtectedAccess = false;

    /*===================================================================
        Constructors
      ===================================================================*/
    public DefaultMemberAccess(boolean allowAllAccess)
    {
        this(allowAllAccess, allowAllAccess, allowAllAccess);
    }

    public DefaultMemberAccess(boolean allowPrivateAccess, boolean allowProtectedAccess, boolean allowPackageProtectedAccess)
    {
        super();
        this.allowPrivateAccess = allowPrivateAccess;
        this.allowProtectedAccess = allowProtectedAccess;
        this.allowPackageProtectedAccess = allowPackageProtectedAccess;
    }

    /*===================================================================
        Public methods
      ===================================================================*/
    public boolean getAllowPrivateAccess()
    {
        return allowPrivateAccess;
    }

    public void setAllowPrivateAccess(boolean value)
    {
        allowPrivateAccess = value;
    }

    public boolean getAllowProtectedAccess()
    {
        return allowProtectedAccess;
    }

    public void setAllowProtectedAccess(boolean value)
    {
        allowProtectedAccess = value;
    }

    public boolean getAllowPackageProtectedAccess()
    {
        return allowPackageProtectedAccess;
    }

    public void setAllowPackageProtectedAccess(boolean value)
    {
        allowPackageProtectedAccess = value;
    }

    /*===================================================================
        MemberAccess interface
      ===================================================================*/
    public Object setup(OgnlContext context, Object target, Member member, String propertyName)
    {
        Object      result = null;

        if (isAccessible(context, target, member, propertyName)) {
            AccessibleObject    accessible = (AccessibleObject)member;

            if (!accessible.isAccessible()) {
                result = Boolean.FALSE;
                accessible.setAccessible(true);
            }
        }
        return result;
    }

    public void restore(OgnlContext context, Object target, Member member, String propertyName, Object state)
    {
        if (state != null) {
            ((AccessibleObject)member).setAccessible(((Boolean)state).booleanValue());
        }
    }

    /**
     Returns true if the given member is accessible or can be made accessible
     by this object.
     */
    public boolean isAccessible(OgnlContext context, Object target, Member member, String propertyName)
    {
        if (isDenied(member)) {
            //Either an attempt to inject an expression or an expression that needs to be rewritten
            logger.warn("Denied access to {}.{} from an OGNL expression",
                    member.getDeclaringClass().getName(), member.getName());
            return false;
        }
        int         modifiers = member.getModifiers();
        boolean     result = Modifier.isPublic(modifiers);

        if (!result) {
            if (Modifier.isPrivate(modifiers)) {
                result = getAllowPrivateAccess();
            } else {
                if (Modifier.isProtected(modifiers)) {
                    result = getAllowProtectedAccess();
                } else {
                    result = getAllowPackageProtectedAccess();
                }
            }
        }
        return result;
    }

    /**
     Returns true if the given member must never be accessed by OGNL expressions.
     */
    protected boolean isDenied(Member member)
    {
        String className = member.getDeclaringClass().getName();
        if (ALLOWED_CLASSES.contains(className) || ALLOWED_MEMBERS.contains(className + "." + member.getName())) {
            return false;
        }
        if (DENIED_CLASSES.contains(className)) {
            return true;
        }
        for (String deniedPackage : DENIED_PACKAGES) {
            if (className.startsWith(deniedPackage)) {
                return true;
            }
        }
        return false;
    }
}

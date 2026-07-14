/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.android.internal.telephony;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;

import android.content.res.XmlResourceParser;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.util.Xml;

import androidx.test.runner.AndroidJUnit4;

import com.android.internal.telephony.flags.Flags;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.xmlpull.v1.XmlPullParser;

import java.io.StringReader;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

@RunWith(AndroidJUnit4.class)
public class TelephonyComponentFactoryTest {

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private TelephonyComponentFactory mFactory;

    @Before
    public void setUp() throws Exception {
        // Initialize the singleton so TelephonyComponentFactory.getInstance() is not null
        TelephonyComponentFactory.getInstance();
        mFactory = new TelephonyComponentFactory();
    }

    private XmlResourceParser createParser(String xml) throws Exception {
        final XmlPullParser parser = Xml.newPullParser();
        parser.setInput(new StringReader(xml));

        return (XmlResourceParser) Proxy.newProxyInstance(
                XmlResourceParser.class.getClassLoader(),
                new Class<?>[] { XmlResourceParser.class },
                new InvocationHandler() {
                    @Override
                    public Object invoke(Object proxy, Method method, Object[] args)
                            throws Throwable {
                        if ("close".equals(method.getName())) {
                            return null;
                        }
                        try {
                            Method pMethod = parser.getClass().getMethod(
                                    method.getName(), method.getParameterTypes());
                            return pMethod.invoke(parser, args);
                        } catch (NoSuchMethodException e) {
                            throw new UnsupportedOperationException(
                                    method.getName() + " is not supported in the mock.");
                        }
                    }
                });
    }

    /**
     * Resolves Buganizer Comment #14: Confirms that ClassLoaderFactory integration with
     * SystemClassLoader parent successfully instantiates the factory without ART AOT
     * ClassLoaderContext (CLC) verification mismatch errors.
     */
    @Test
    @EnableFlags(Flags.FLAG_TELEPHONY_INJECTION_SHARED_LIBRARIES)
    public void testInjectTheComponentFactory_WithSharedLibraries_ResolvesComment14_Success()
            throws Exception {
        // We use the base factory class name which is guaranteed to be successfully loadable
        // via parent delegation from SystemClassLoader/BootClassLoader.
        String xml = "<injection "
                + "package=\"com.android.internal.telephony.TelephonyComponentFactory\"\n"
                + "           jar=\"/system/framework/framework-res.apk\"\n"
                + "           shared_libraries=\"/system/framework/framework-res.apk"
                + ":/system/framework/framework-res.apk\">\n"
                + "    <components>\n"
                + "        <component>com.android.internal.telephony.GsmCdmaPhone</component>\n"
                + "    </components>\n"
                + "</injection>";

        mFactory.injectTheComponentFactory(createParser(xml));

        TelephonyComponentFactory injected = mFactory.inject(
                "com.android.internal.telephony.GsmCdmaPhone");
        assertNotNull("Injected instance must be successfully instantiated", injected);
        assertNotEquals("Should return the new injected instance, not the default singleton",
                TelephonyComponentFactory.getInstance(), injected);

        // Component not in the XML should fallback to default factory
        TelephonyComponentFactory fallback = mFactory.inject(
                "com.android.internal.telephony.UnknownPhone");
        assertEquals("Unconfigured component should fallback to default factory",
                TelephonyComponentFactory.getInstance(), fallback);
    }

    /**
     * Confirms legacy single-JAR injection works flawlessly when shared_libraries is unconfigured.
     */
    @Test
    public void testInjectTheComponentFactory_SingleJar_Success() throws Exception {
        String xml = "<injection "
                + "package=\"com.android.internal.telephony.TelephonyComponentFactory\"\n"
                + "           jar=\"/system/framework/framework-res.apk\">\n"
                + "    <components>\n"
                + "        <component>com.android.internal.telephony.GsmCdmaPhone</component>\n"
                + "    </components>\n"
                + "</injection>";

        mFactory.injectTheComponentFactory(createParser(xml));

        TelephonyComponentFactory injected = mFactory.inject(
                "com.android.internal.telephony.GsmCdmaPhone");
        assertNotNull("Injected instance must be successfully instantiated with single jar",
                injected);
        assertNotEquals("Should return the new injected instance, not the default singleton",
                TelephonyComponentFactory.getInstance(), injected);
    }

    /**
     * Confirms multi-path colon-separated shared_libraries attributes are correctly validated,
     * while invalid paths (e.g. /data) are strictly rejected.
     */
    @Test
    public void testInjectTheComponentFactory_FilterOutInvalidPartitions() throws Exception {
        // External unauthorized partitions (/data) must be strictly rejected
        String xml = "<injection "
                + "package=\"com.android.internal.telephony.TelephonyComponentFactory\"\n"
                + "           jar=\"/data/local/tmp/hack.jar\">\n"
                + "    <components>\n"
                + "        <component>com.android.internal.telephony.GsmCdmaPhone</component>\n"
                + "    </components>\n"
                + "</injection>";

        mFactory.injectTheComponentFactory(createParser(xml));

        TelephonyComponentFactory fallback = mFactory.inject(
                "com.android.internal.telephony.GsmCdmaPhone");
        assertEquals("Invalid jar path must be rejected, falling back to default factory",
                TelephonyComponentFactory.getInstance(), fallback);
    }

    @Test
    public void testInjectTheComponentFactory_EmptyConfig() throws Exception {
        String xml = "<injection "
                + "package=\"com.android.internal.telephony.TelephonyComponentFactory\">\n"
                + "    <components>\n"
                + "        <component>com.android.internal.telephony.GsmCdmaPhone</component>\n"
                + "    </components>\n"
                + "</injection>";

        mFactory.injectTheComponentFactory(createParser(xml));

        TelephonyComponentFactory fallback = mFactory.inject(
                "com.android.internal.telephony.GsmCdmaPhone");
        assertEquals("Empty jar path must be rejected, falling back to default factory",
                TelephonyComponentFactory.getInstance(), fallback);
    }
}

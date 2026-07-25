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
import static org.mockito.Mockito.doReturn;

import android.content.res.XmlResourceParser;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.util.Xml;

import com.android.internal.telephony.flags.Flags;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;
import org.xmlpull.v1.XmlPullParser;

import java.io.StringReader;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

@RunWith(JUnit4.class)
public class TelephonyComponentFactoryTest extends TelephonyTest {

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    private TelephonyComponentFactory mFactory;

    @Before
    public void setUp() throws Exception {
        super.setUp(getClass().getSimpleName());
        doReturn(getClass().getClassLoader()).when(mContext).getClassLoader();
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

    @Test
    public void testGetInstance() {
        assertNotNull(TelephonyComponentFactory.getInstance());
    }

    @Test
    @EnableFlags(Flags.FLAG_TELEPHONY_INJECTION_SINGLE_CLASS_LOADER)
    public void testInjectTheComponentFactory_WithContext_SingleClassLoaderEnabled()
            throws Exception {
        String xml = "<injection "
                + "package=\"com.android.internal.telephony.TelephonyComponentFactory\"\n"
                + "           jar=\"/system/framework/framework-res.apk\">\n"
                + "    <components>\n"
                + "        <component>com.android.internal.telephony.GsmCdmaPhone</component>\n"
                + "    </components>\n"
                + "</injection>";

        mFactory.injectTheComponentFactory(createParser(xml), mContext);

        TelephonyComponentFactory injected = mFactory.inject(
                "com.android.internal.telephony.GsmCdmaPhone");
        assertNotNull("Injected instance must be successfully instantiated", injected);
        assertNotEquals("Should return the new injected instance, not the default singleton",
                TelephonyComponentFactory.getInstance(), injected);
    }

    @Test
    @DisableFlags(Flags.FLAG_TELEPHONY_INJECTION_SINGLE_CLASS_LOADER)
    public void testInjectTheComponentFactory_WithContext_SingleClassLoaderDisabled()
            throws Exception {
        String xml = "<injection "
                + "package=\"com.android.internal.telephony.TelephonyComponentFactory\"\n"
                + "           jar=\"/system/framework/framework-res.apk\">\n"
                + "    <components>\n"
                + "        <component>com.android.internal.telephony.GsmCdmaPhone</component>\n"
                + "    </components>\n"
                + "</injection>";

        mFactory.injectTheComponentFactory(createParser(xml), mContext);

        TelephonyComponentFactory injected = mFactory.inject(
                "com.android.internal.telephony.GsmCdmaPhone");
        assertNotNull("Injected instance must be successfully instantiated", injected);
        assertNotEquals("Should return the new injected instance, not the default singleton",
                TelephonyComponentFactory.getInstance(), injected);
    }

    @Test
    public void testInjectTheComponentFactory_SingleJar_Success() throws Exception {
        String xml = "<injection "
                + "package=\"com.android.internal.telephony.TelephonyComponentFactory\"\n"
                + "           jar=\"/system/framework/framework-res.apk\">\n"
                + "    <components>\n"
                + "        <component>com.android.internal.telephony.GsmCdmaPhone</component>\n"
                + "    </components>\n"
                + "</injection>";

        mFactory.injectTheComponentFactory(createParser(xml), mContext);

        TelephonyComponentFactory injected = mFactory.inject(
                "com.android.internal.telephony.GsmCdmaPhone");
        assertNotNull("Injected instance must be successfully instantiated with single jar",
                injected);
        assertNotEquals("Should return the new injected instance, not the default singleton",
                TelephonyComponentFactory.getInstance(), injected);
    }

    @Test
    public void testInjectTheComponentFactory_FilterOutInvalidPartitions() throws Exception {
        String xml = "<injection "
                + "package=\"com.android.internal.telephony.TelephonyComponentFactory\"\n"
                + "           jar=\"/data/local/tmp/hack.jar\">\n"
                + "    <components>\n"
                + "        <component>com.android.internal.telephony.GsmCdmaPhone</component>\n"
                + "    </components>\n"
                + "</injection>";

        mFactory.injectTheComponentFactory(createParser(xml), mContext);

        TelephonyComponentFactory fallback = mFactory.inject(
                "com.android.internal.telephony.GsmCdmaPhone");
        assertEquals("Invalid jar path must be rejected, falling back to default factory",
                TelephonyComponentFactory.getInstance(), fallback);
    }
}

package com.manydesigns.portofino.stripes;

import com.manydesigns.portofino.files.SimpleTempFileService;
import com.manydesigns.portofino.files.TempFile;
import com.manydesigns.portofino.files.TempFileService;
import net.sourceforge.stripes.action.FileBean;
import org.apache.commons.fileupload2.core.FileUploadFileCountLimitException;
import org.apache.commons.io.IOUtils;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.testng.Assert.*;

/**
 * Limits on the number of parts of multipart requests (CVE-2023-24998-like denial of service) and cleanup of the
 * temporary files of rejected requests.
 */
public class StreamingCommonsMultipartWrapperTest {

    static final String BOUNDARY = "----PortofinoTestBoundary";

    TempFileService originalTempFileService;
    List<SimpleTempFileService.SimpleTempFile> tempFiles = new ArrayList<>();

    @BeforeMethod
    public void setUp() {
        originalTempFileService = TempFileService.getInstance();
        tempFiles.clear();
        TempFileService.setInstance(new SimpleTempFileService() {
            @Override
            public TempFile newTempFile(String mimeType, String name) throws IOException {
                SimpleTempFile tempFile = (SimpleTempFile) super.newTempFile(mimeType, name);
                tempFiles.add(tempFile);
                return tempFile;
            }
        });
    }

    @AfterMethod
    public void tearDown() {
        tempFiles.forEach(TempFile::dispose);
        TempFileService.setInstance(originalTempFileService);
    }

    @Test
    public void testWithinLimit() throws Exception {
        StreamingCommonsMultipartWrapper wrapper = newWrapper(4);
        wrapper.build(request(new Body().field("a", "1").field("a", "2").field("b", "è").file("f", "x.txt", "data")),
                tempDir(), 1024 * 1024);

        assertEquals(wrapper.getParameterValues("a"), new String[] { "1", "2" });
        assertEquals(wrapper.getParameterValues("b"), new String[] { "è" });
        FileBean file = wrapper.getFileParameterValue("f");
        assertEquals(file.getFileName(), "x.txt");
        try (InputStream inputStream = file.getInputStream()) {
            assertEquals(IOUtils.toString(inputStream, StandardCharsets.UTF_8), "data");
        }
        assertEquals(file.getSize(), 4);
    }

    @Test
    public void testTooManyParts() {
        Body body = new Body().file("f1", "1.txt", "one").file("f2", "2.txt", "two");
        for (int i = 0; i < 10; i++) {
            body.field("p" + i, "v");
        }
        StreamingCommonsMultipartWrapper wrapper = newWrapper(5);
        IOException e = expectThrows(IOException.class, () -> wrapper.build(request(body), tempDir(), 1024 * 1024));
        assertTrue(e.getCause() instanceof FileUploadFileCountLimitException, String.valueOf(e.getCause()));
        assertEquals(tempFiles.size(), 2);
        for (SimpleTempFileService.SimpleTempFile tempFile : tempFiles) {
            assertFalse(tempFile.file.exists(), tempFile.file + " was not deleted");
        }
    }

    @Test
    public void testNoLimit() throws Exception {
        Body body = new Body();
        for (int i = 0; i < 2000; i++) {
            body.field("p" + i, "v");
        }
        StreamingCommonsMultipartWrapper wrapper = newWrapper(-1);
        wrapper.build(request(body), tempDir(), 1024 * 1024);
        assertEquals(wrapper.getParameterValues("p1999"), new String[] { "v" });
    }

    @Test
    public void testDefaultLimit() {
        //Without a Stripes configuration, the default applies
        assertEquals(new StreamingCommonsMultipartWrapper().getMaxPartCount(),
                StreamingCommonsMultipartWrapper.DEFAULT_MAX_PART_COUNT);
    }

    @Test
    public void testRepeatedFileParameter() throws Exception {
        StreamingCommonsMultipartWrapper wrapper = newWrapper(10);
        wrapper.build(request(new Body().file("f", "1.txt", "one").file("f", "2.txt", "two")), tempDir(), 1024 * 1024);
        assertEquals(wrapper.getFileParameterValue("f").getFileName(), "2.txt");
        assertFalse(tempFiles.get(0).file.exists());
        assertTrue(tempFiles.get(1).file.exists());
    }

    @Test
    public void testFileNamesNotUsedForTempFiles() throws Exception {
        String longName = "a".repeat(300) + ".txt";
        String[] names = { "../../etc/passwd", "dir/sub/x.txt", "C:\\Users\\me\\x.txt", longName };
        Body body = new Body();
        for (int i = 0; i < names.length; i++) {
            body.file("f" + i, names[i], "content" + i);
        }
        StreamingCommonsMultipartWrapper wrapper = newWrapper(10);
        wrapper.build(request(body), tempDir(), 1024 * 1024);

        for (int i = 0; i < names.length; i++) {
            FileBean file = wrapper.getFileParameterValue("f" + i);
            try (InputStream inputStream = file.getInputStream()) {
                assertEquals(IOUtils.toString(inputStream, StandardCharsets.UTF_8), "content" + i);
            }
        }
        assertEquals(tempFiles.size(), names.length);
        for (SimpleTempFileService.SimpleTempFile tempFile : tempFiles) {
            assertEquals(tempFile.file.getParentFile().getCanonicalFile(), tempDir().getCanonicalFile());
            assertTrue(tempFile.file.getName().startsWith("portofino-"), tempFile.file.getName());
        }
    }

    static StreamingCommonsMultipartWrapper newWrapper(long maxPartCount) {
        return new StreamingCommonsMultipartWrapper() {
            @Override
            protected long getMaxPartCount() {
                return maxPartCount;
            }
        };
    }

    static File tempDir() {
        return new File(System.getProperty("java.io.tmpdir"));
    }

    static class Body {
        final StringBuilder sb = new StringBuilder();

        Body field(String name, String value) {
            sb.append("--").append(BOUNDARY).append("\r\n")
              .append("Content-Disposition: form-data; name=\"").append(name).append("\"\r\n\r\n")
              .append(value).append("\r\n");
            return this;
        }

        Body file(String name, String fileName, String content) {
            sb.append("--").append(BOUNDARY).append("\r\n")
              .append("Content-Disposition: form-data; name=\"").append(name)
              .append("\"; filename=\"").append(fileName).append("\"\r\n")
              .append("Content-Type: text/plain\r\n\r\n")
              .append(content).append("\r\n");
            return this;
        }

        byte[] toBytes() {
            return (sb + "--" + BOUNDARY + "--\r\n").getBytes(StandardCharsets.UTF_8);
        }
    }

    static HttpServletRequest request(Body body) {
        byte[] bytes = body.toBytes();
        ByteArrayInputStream input = new ByteArrayInputStream(bytes);
        ServletInputStream servletInputStream = new ServletInputStream() {
            public int read() { return input.read(); }
            public int read(byte[] b, int off, int len) { return input.read(b, off, len); }
            public boolean isFinished() { return input.available() == 0; }
            public boolean isReady() { return true; }
            public void setReadListener(ReadListener readListener) {}
        };
        return (HttpServletRequest) Proxy.newProxyInstance(
                HttpServletRequest.class.getClassLoader(), new Class[] { HttpServletRequest.class },
                (p, method, args) -> {
                    switch (method.getName()) {
                        case "getMethod": return "POST";
                        case "getContentType": return "multipart/form-data; boundary=" + BOUNDARY;
                        case "getCharacterEncoding": return "UTF-8";
                        case "getContentLength": return bytes.length;
                        case "getContentLengthLong": return (long) bytes.length;
                        case "getInputStream": return servletInputStream;
                        case "getRequestURI": return "/upload";
                        case "hashCode": return System.identityHashCode(p);
                        case "equals": return p == args[0];
                        default: return null;
                    }
                });
    }
}

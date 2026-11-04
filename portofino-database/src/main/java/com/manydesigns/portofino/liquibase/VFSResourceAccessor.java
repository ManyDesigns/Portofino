package com.manydesigns.portofino.liquibase;

import liquibase.resource.AbstractResource;
import liquibase.resource.AbstractResourceAccessor;
import liquibase.resource.Resource;
import org.apache.commons.vfs2.FileObject;
import org.apache.commons.vfs2.FileSystemException;
import org.apache.commons.vfs2.FileType;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class VFSResourceAccessor extends AbstractResourceAccessor {

    protected final FileObject base;

    public VFSResourceAccessor(FileObject base) {
        this.base = base;
    }

    @Override
    public List<Resource> search(String path, boolean recursive) throws IOException {
        FileObject dir = resolveFile(path);
        List<Resource> result = new ArrayList<>();
        if (dir.getType() == FileType.FOLDER) {
            getContents(dir, recursive, result);
        }
        return result;
    }

    @Override
    public List<Resource> getAll(String path) throws IOException {
        FileObject file = resolveFile(path);
        if (file.exists() && file.isFile()) {
            return Collections.singletonList(new VFSResource(path, file));
        } else {
            return Collections.emptyList();
        }
    }

    @Override
    public List<String> describeLocations() {
        return Collections.singletonList(base.getPublicURIString());
    }

    @Override
    public void close() {}

    protected FileObject resolveFile(String path) throws FileSystemException {
        String relativePath = path.replace('\\', '/');
        while (relativePath.startsWith("/")) {
            relativePath = relativePath.substring(1);
        }
        return base.resolveFile(relativePath);
    }

    protected void getContents(FileObject root, boolean recursive, List<Resource> result) throws FileSystemException {
        FileObject[] files = root.getChildren();
        if (files == null) {
            return;
        }
        for (FileObject file : files) {
            if (file.getType() == FileType.FOLDER) {
                if (recursive) {
                    getContents(file, true, result);
                }
            } else {
                result.add(new VFSResource(base.getName().getRelativeName(file.getName()), file));
            }
        }
    }

    protected class VFSResource extends AbstractResource {

        protected final FileObject file;

        public VFSResource(String path, FileObject file) throws FileSystemException {
            super(path, file.getURI());
            this.file = file;
        }

        @Override
        public InputStream openInputStream() throws IOException {
            return file.getContent().getInputStream();
        }

        @Override
        public boolean exists() {
            try {
                return file.exists();
            } catch (FileSystemException e) {
                return false;
            }
        }

        @Override
        public Resource resolve(String other) {
            return resolveResource(resolvePath(other));
        }

        @Override
        public Resource resolveSibling(String other) {
            return resolveResource(resolveSiblingPath(other));
        }

        protected Resource resolveResource(String path) {
            try {
                return new VFSResource(path, resolveFile(path));
            } catch (FileSystemException e) {
                throw new IllegalArgumentException("Cannot resolve " + path, e);
            }
        }
    }

}

package com.gamer.data.gdg.excel;

import java.io.File;
import java.io.InputStream;
import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.xml.parsers.SAXParserFactory;

import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.xml.sax.XMLReader;

import com.gamer.data.util.IoUtils;

/** XLSX 共用的文件读锁、Sheet 流定位与 SAX 解析器。 */
public final class XlsxStreams {

    /** 规范文件路径 → 读锁，确保 SAX 和 StAX 对同一文件使用相同锁。 */
    private static final Map<String, Object> READ_LOCKS = new ConcurrentHashMap<>();

    private XlsxStreams() {}

    /**
     * @param xlsxFile Excel 文件
     * @return 该文件共用的读锁
     * @throws Exception 无法解析文件规范路径
     */
    public static Object readLockFor(File xlsxFile) throws Exception {
        String key = xlsxFile.getCanonicalPath();
        Object lock = READ_LOCKS.get(key);
        if (lock == null) {
            Object created = new Object();
            Object existing = READ_LOCKS.putIfAbsent(key, created);
            lock = existing != null ? existing : created;
        }
        return lock;
    }

    /**
     * 关闭未选中的 Sheet 流；返回的目标流由调用方关闭。
     *
     * @param reader 已打开的工作簿读取器
     * @param targetName Sheet 名称
     * @return Sheet 流，未找到则为空
     * @throws Exception 读取失败
     */
    public static InputStream openSheetStream(XSSFReader reader, String targetName) throws Exception {
        Iterator<InputStream> sheets = reader.getSheetsData();
        XSSFReader.SheetIterator shIt = (XSSFReader.SheetIterator) sheets;
        while (shIt.hasNext()) {
            InputStream stream = shIt.next();
            String name = shIt.getSheetName();
            if (name != null && name.equals(targetName)) {
                return stream;
            }
            IoUtils.closeQuietly(stream);
        }
        return null;
    }

    /**
     * @return 识别命名空间的 SAX 解析器
     * @throws Exception 创建解析器失败
     */
    public static XMLReader newNamespaceAwareXmlReader() throws Exception {
        SAXParserFactory factory = SAXParserFactory.newInstance();
        factory.setNamespaceAware(true);
        return factory.newSAXParser().getXMLReader();
    }
}

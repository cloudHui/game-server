package com.gamer.data.file.db;

import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JTree;
import javax.swing.SwingWorker;
import javax.swing.ToolTipManager;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeCellRenderer;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;

import com.gamer.data.file.config.DbConfig;
import com.gamer.data.file.keep.RowEdit;
import com.gamer.data.ui.ViewUi;

/**
 * 数据库浏览：左侧连接 / 库 / 表，右侧可关闭的数据页和 SQL 页。
 */
public final class BrowseModule {

    /** 加载中占位 */
    private static final String LOADING = "正在加载...";

    /** 单击后重试 */
    private static final String FAILED = "加载失败，单击重试";

    /** 还没打开页签时的底栏 */
    private static final String IDLE = "单击连接展开库，单击库展开表，单击表查看数据";

    /** 连通过的连接用绿色圆点 */
    private static final Color ALIVE = new Color(22, 140, 70);

    /** 父窗口 */
    private final Component owner;

    /** 外挂 jar */
    private final JarLoader jarLoader = new JarLoader();

    /** proto 解码器 */
    private final ProtoBlobDecoder decoder = new ProtoBlobDecoder();

    /** JDBC */
    private final JdbcClient jdbcClient = new JdbcClient();

    /** 界面日志，构造里赋值 */
    private final UiLog uiLog;

    /** 根面板 */
    private final JPanel view = new JPanel(new BorderLayout(6, 6));

    /** 右侧欢迎页 / 页签 */
    private final CardLayout rightCards = new CardLayout();

    /** 右侧卡片 */
    private final JPanel rightStack = new JPanel(rightCards);

    /** 数据页和 SQL 页 */
    private JTabbedPane workTabs;

    /** 连接名、库名、表名或注释 */
    private final JTextField searchField = new JTextField();

    /** 全部连接节点。筛选时从这里挂回树，摘掉的节点加载回调仍能写回。 */
    private final List<DefaultMutableTreeNode> serverNodes = new ArrayList<>();

    /** 连接与表树 */
    private final JTree browseTree = new JTree(new DefaultMutableTreeNode("连接"));

    /** 底栏：地址、库名、最近状态 */
    private final JLabel statusLabel = new JLabel(" ");

    /** jar 是否已装上 */
    private boolean jarsReady;

    /**
     * @param owner
     *            父窗口
     */
    public BrowseModule(Component owner) {
        this.owner = owner;
        JTextArea logArea = new JTextArea(3, 80);
        logArea.setEditable(false);
        ViewUi.log(logArea);
        uiLog = new UiLog(logArea);
        buildView(logArea);
        reloadConnectionTree();
        paintStatus(null, IDLE);
        uiLog.info("数据库 Tab 就绪");
    }

    /**
     * @return Tab 面板
     */
    public JPanel getView() {
        return view;
    }

    /**
     * @return 对话框父窗口
     */
    Component owner() {
        return owner;
    }

    /** @return 外挂 jar */
    JarLoader jars() {
        return jarLoader;
    }

    /**
     * @return mysql 驱动 ClassLoader
     * @throws Exception
     *             jar 不存在或加载失败
     */
    ClassLoader mysql() throws Exception {
        return jarLoader.getMysqlLoader(DbConfig.MYSQL_JAR);
    }

    /** @return JDBC */
    JdbcClient jdbc() {
        return jdbcClient;
    }

    /**
     * @return proto 解码器
     */
    ProtoBlobDecoder decoder() {
        return decoder;
    }

    /**
     * 查询线程里把解码器绑到当前 proto jar。
     *
     * @throws Exception
     *             加载失败
     */
    void bindDecoder() throws Exception {
        decoder.bindClassLoader(jarLoader.getProtoLoader(DbConfig.PROTO_JAR, DbConfig.PROTOBUF_JAVA_JAR));
    }

    /**
     * 懒加载 jar。
     *
     * @return 可以查库时 true
     */
    boolean ensureJars() {
        if (jarsReady) {
            return true;
        }
        uiLog.info("加载 jar: mysql=" + DbConfig.MYSQL_JAR);
        uiLog.info("加载 jar: proto=" + DbConfig.PROTO_JAR);
        uiLog.info("加载 jar: protobuf-java=" + DbConfig.PROTOBUF_JAVA_JAR);
        try {
            jarLoader.getMysqlLoader(DbConfig.MYSQL_JAR);
            bindDecoder();
            jarsReady = true;
            uiLog.info("jar 加载成功");
            return true;
        } catch (Exception e) {
            uiLog.error("jar 加载失败: " + e.getMessage());
            JOptionPane.showMessageDialog(owner,
                "加载 jar 失败:\nprotoJar=" + DbConfig.PROTO_JAR + "\nprotobufJavaJar=" + DbConfig.PROTOBUF_JAVA_JAR
                    + "\nmysqlJar=" + DbConfig.MYSQL_JAR + "\n\n" + e.getMessage(),
                "错误", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    /**
     * 日志加上弹窗。正文是动作和数据库报错。
     *
     * @param action
     *            失败的动作，例如「读取表失败」
     * @param error
     *            异常
     */
    void showError(String action, Throwable error) {
        String message = UiLog.errorText(error);
        uiLog.error(action + ": " + message);
        JOptionPane.showMessageDialog(owner, action + ": " + message, "错误", JOptionPane.ERROR_MESSAGE);
    }

    /**
     * 只有这个页签正在前面时才改底栏，避免后台查询盖住当前页。
     *
     * @param sheet
     *            发出状态的页签
     * @param message
     *            状态
     */
    void status(WorkSheet sheet, String message) {
        if (front() != sheet) {
            return;
        }
        paintStatus(sheet.config(), message);
    }

    /**
     * 上工具条、左树、右页签、底状态。
     *
     * @param logArea
     *            短日志
     */
    private void buildView(JTextArea logArea) {
        ViewUi.statusBar(statusLabel);
        ViewUi.page(view, 4, 8, 4, 8);
        workTabs = ViewUi.tabs();
        workTabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        workTabs.addChangeListener(e -> {
            WorkSheet sheet = front();
            if (sheet != null) {
                paintStatus(sheet.config(), sheet.statusText());
            }
        });
        rightStack.setOpaque(false);
        rightStack.add(buildWelcome(), "welcome");
        rightStack.add(workTabs, "tabs");
        rightCards.show(rightStack, "welcome");

        JScrollPane logScroll = ViewUi.scroll(logArea);
        logScroll.setPreferredSize(new Dimension(80, 68));
        JPanel foot = new JPanel(new BorderLayout(0, 4));
        foot.setOpaque(false);
        foot.add(logScroll, BorderLayout.CENTER);
        foot.add(statusLabel, BorderLayout.SOUTH);

        view.add(buildToolbar(), BorderLayout.NORTH);
        view.add(ViewUi.splitH(buildTreePanel(), rightStack, 0.28), BorderLayout.CENTER);
        view.add(foot, BorderLayout.SOUTH);
    }

    /**
     * @return 工具条
     */
    private JPanel buildToolbar() {
        return ViewUi.row(ViewUi.primary(ViewUi.click("新建查询", this::onNewQuery)),
            ViewUi.click("测试连接", this::onTestConnection), ViewUi.click("关闭连接", this::onCloseConnection),
            ViewUi.click("刷新", this::refreshSelected), ViewUi.click("编辑连接", this::onEditConnections),
            ViewUi.click("编辑规则", this::onEditRules), ViewUi.click("重载 jar", this::onReloadProtoJar));
    }

    /**
     * @return 还没打开内容时的空页
     */
    private JPanel buildWelcome() {
        JPanel panel = new JPanel(new GridBagLayout());
        panel.setOpaque(false);
        JPanel box = new JPanel(new BorderLayout(0, 6));
        box.setOpaque(false);
        JLabel title = ViewUi.label("还没有打开内容");
        title.setFont(ViewUi.FONT_B);
        box.add(title, BorderLayout.NORTH);
        box.add(ViewUi.hint("单击连接展开库，单击库展开表，单击表打开数据，或点「新建查询」。"), BorderLayout.CENTER);
        panel.add(box);
        return panel;
    }

    /**
     * @return 左侧搜索和对象树
     */
    private JPanel buildTreePanel() {
        ViewUi.tree(browseTree);
        browseTree.setRootVisible(false);
        browseTree.setShowsRootHandles(true);
        browseTree.setRowHeight(24);
        browseTree.setToggleClickCount(0);
        browseTree.setCellRenderer(new NavRenderer());
        ToolTipManager.sharedInstance().registerComponent(browseTree);
        browseTree.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                showTreeMenu(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                showTreeMenu(e);
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1 && e.getClickCount() == 1) {
                    onTreeClick(e);
                }
            }
        });

        ViewUi.compactField(searchField);
        ViewUi.fillX(searchField);
        ViewUi.clearOnEscape(searchField);
        searchField.setToolTipText("连接名、库名、表名或注释，Esc 清空");
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                applyTreeFilter();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                applyTreeFilter();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                applyTreeFilter();
            }
        });
        JPanel search = new JPanel(new BorderLayout(6, 0));
        search.setOpaque(false);
        search.add(ViewUi.label("搜索"), BorderLayout.WEST);
        search.add(searchField, BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout(0, 6));
        body.setOpaque(false);
        body.add(search, BorderLayout.NORTH);
        body.add(ViewUi.scroll(browseTree), BorderLayout.CENTER);
        return ViewUi.card("连接", body);
    }

    /**
     * 底栏。有页签打开时，树和测试连接的结果不盖住页签自己的状态。
     *
     * @param config
     *            连接，可以为 null
     * @param message
     *            状态
     */
    private void paintStatus(ConnectionConfig config, String message) {
        String text = config == null ? "" : config.summary();
        if (message != null && !message.isEmpty()) {
            text = text.isEmpty() ? message : text + "    " + message;
        }
        if (text.isEmpty()) {
            text = "未选择连接";
        }
        statusLabel.setText(text);
        statusLabel.setToolTipText(text);
    }

    /**
     * 没有页签在前面时才改底栏。
     *
     * @param config
     *            连接
     * @param message
     *            状态
     */
    private void showIdle(ConnectionConfig config, String message) {
        if (front() != null) {
            return;
        }
        paintStatus(config, message);
    }

    /**
     * @return 当前页签，没有则 null
     */
    private WorkSheet front() {
        if (workTabs == null) {
            return null;
        }
        Component selected = workTabs.getSelectedComponent();
        return selected instanceof WorkSheet ? (WorkSheet) selected : null;
    }

    /**
     * 打开或切到一张表的数据页。
     *
     * @param config
     *            连接
     * @param info
     *            表
     */
    private void openTable(ConnectionConfig config, JdbcClient.TableInfo info) {
        for (int i = 0; i < workTabs.getTabCount(); i++) {
            Component component = workTabs.getComponentAt(i);
            if (component instanceof TablePane && ((TablePane) component).same(config.getAlias(), info.getName())) {
                workTabs.setSelectedComponent(component);
                rightCards.show(rightStack, "tabs");
                return;
            }
        }
        if (!ensureJars()) {
            return;
        }
        addTab(unique(info.getName()), new TablePane(this, config, info));
    }

    /**
     * 新建查询页。选文件取消时不打开。
     *
     * @param config
     *            连接
     * @param file
     *            true 为选择 SQL 文件并执行
     */
    private void openSql(ConnectionConfig config, boolean file) {
        SqlTab tab = new SqlTab(this, config, !file);
        String title = config.getAlias();
        if (file) {
            if (!tab.panel().openFile(config)) {
                return;
            }
            if (tab.panel().openedFile() != null && !tab.panel().openedFile().isEmpty()) {
                title = tab.panel().openedFile();
            }
        }
        addTab(unique(title), tab);
    }

    /**
     * 预填一条 SELECT，不自动执行。
     *
     * @param table
     *            表节点
     */
    private void openTableSql(TreeTable table) {
        String name = table.info.getName();
        if (!WhereBuilder.isSafeIdentifier(name)) {
            JOptionPane.showMessageDialog(owner, "表名无法写入查询: " + name, "提示", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        SqlTab tab = new SqlTab(this, table.config, true);
        tab.panel().setSql("SELECT * FROM `" + name + "` LIMIT " + DbConfig.ROW_LIMIT);
        addTab(unique("查询 " + name), tab);
    }

    /** 用当前选中的库新建查询。没点到库时用这条账号配置里的默认库。 */
    private void onNewQuery() {
        ConnectionConfig config = needConfig();
        if (config != null) {
            openSql(config, false);
        }
    }

    /**
     * @param title
     *            页签名
     * @param content
     *            页签内容，同时是 {@link WorkSheet}
     */
    private void addTab(String title, JComponent content) {
        workTabs.addTab(title, content);
        int index = workTabs.indexOfComponent(content);
        workTabs.setTabComponentAt(index, tabHead(title, content));
        if (content instanceof WorkSheet) {
            workTabs.setToolTipTextAt(index, ((WorkSheet) content).tip());
        }
        rightCards.show(rightStack, "tabs");
        workTabs.setSelectedIndex(index);
    }

    /**
     * @param title
     *            页签名
     * @param content
     *            页签内容
     * @return 带关闭按钮的页签头
     */
    private JComponent tabHead(String title, final JComponent content) {
        JPanel head = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        head.setOpaque(false);
        JLabel close = new JLabel("×");
        close.setFont(ViewUi.FONT);
        close.setForeground(ViewUi.HINT);
        close.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        close.setToolTipText("关闭");
        close.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                closeTab(content);
            }
        });
        head.add(ViewUi.label(title));
        head.add(close);
        return head;
    }

    /**
     * 关掉一个页签。最后一个关掉后回到空页。
     *
     * @param content
     *            页签内容
     */
    private void closeTab(JComponent content) {
        if (content instanceof WorkSheet) {
            ((WorkSheet) content).dispose();
        }
        int index = workTabs.indexOfComponent(content);
        if (index >= 0) {
            workTabs.remove(index);
        }
        if (workTabs.getTabCount() == 0) {
            rightCards.show(rightStack, "welcome");
            paintStatus(null, IDLE);
        }
    }

    /**
     * 关掉同一账号下已经打开的表和 SQL。库名不同也算同一账号。
     *
     * @param server
     *            账号节点
     */
    private void closeAccount(TreeServer server) {
        for (int i = workTabs.getTabCount() - 1; i >= 0; i--) {
            Component component = workTabs.getComponentAt(i);
            if (!(component instanceof WorkSheet)) {
                continue;
            }
            ConnectionConfig config = ((WorkSheet) component).config();
            if (config != null && server.sameAccount(config)) {
                closeTab((JComponent) component);
            }
        }
    }

    /**
     * @param base
     *            期望的名字
     * @return 不重复的页签名
     */
    private String unique(String base) {
        String name = base == null || base.isEmpty() ? "查询" : base;
        for (int i = 1; i < 100; i++) {
            String next = i == 1 ? name : name + " " + i;
            if (!hasTitle(next)) {
                return next;
            }
        }
        return name + " " + System.currentTimeMillis();
    }

    /**
     * @param title
     *            页签名
     * @return 已经有这个名字
     */
    private boolean hasTitle(String title) {
        for (int i = 0; i < workTabs.getTabCount(); i++) {
            if (title.equals(workTabs.getTitleAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按 DbConfig 重画连接树。
     */
    public void reloadConnections() {
        reloadConnectionTree();
    }

    /** 同一账号的多条配置合成一个节点，库在单击后再列出来。 */
    private void reloadConnectionTree() {
        serverNodes.clear();
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("连接");
        List<ConnectionConfig> rows = DbConfig.connections();
        List<List<ConnectionConfig>> groups = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            ConnectionConfig config = rows.get(i);
            List<ConnectionConfig> group = null;
            for (int g = 0; g < groups.size(); g++) {
                if (sameAccount(groups.get(g).get(0), config)) {
                    group = groups.get(g);
                    break;
                }
            }
            if (group == null) {
                group = new ArrayList<>();
                groups.add(group);
            }
            group.add(config);
        }
        for (int i = 0; i < groups.size(); i++) {
            serverNodes.add(new DefaultMutableTreeNode(new TreeServer(groups.get(i))));
        }
        browseTree.setModel(new DefaultTreeModel(root));
        browseTree.setRootVisible(false);
        applyTreeFilter();
    }

    /**
     * 地址、端口、用户、密码都相同就视为同一账号。
     *
     * @param left
     *            连接
     * @param right
     *            连接
     * @return 是否同一账号
     */
    private static boolean sameAccount(ConnectionConfig left, ConnectionConfig right) {
        return left.getHost().equals(right.getHost()) && left.getPort() == right.getPort()
            && left.getUser().equals(right.getUser()) && left.getPassword().equals(right.getPassword());
    }

    /** 按搜索框重挂连接、库、表。关键字为空时恢复全部已加载节点。 */
    private void applyTreeFilter() {
        if (browseTree.getModel() == null || browseTree.getModel().getRoot() == null) {
            return;
        }
        DefaultTreeModel model = (DefaultTreeModel) browseTree.getModel();
        DefaultMutableTreeNode root = (DefaultMutableTreeNode) model.getRoot();
        root.removeAllChildren();
        String query = queryText();
        for (int i = 0; i < serverNodes.size(); i++) {
            DefaultMutableTreeNode serverNode = serverNodes.get(i);
            if (!showServerNode((TreeServer) serverNode.getUserObject(), query)) {
                continue;
            }
            fillServer(serverNode, query);
            root.add(serverNode);
        }
        model.nodeStructureChanged(root);
        for (int i = 0; i < root.getChildCount(); i++) {
            expandVisible((DefaultMutableTreeNode) root.getChildAt(i), query);
        }
    }

    /**
     * 连接名命中，或下面已加载的库/表命中，才留下。未加载时只看连接名。
     *
     * @param server
     *            账号
     * @param query
     *            小写关键字，空串表示不过滤
     * @return 是否显示
     */
    private boolean showServerNode(TreeServer server, String query) {
        if (contains(server.title, query)) {
            return true;
        }
        if (server.dbs == null) {
            return false;
        }
        for (int i = 0; i < server.dbs.size(); i++) {
            if (showDb(server.dbs.get(i), query)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 用已缓存的库和表重建一个账号节点。库名或已加载的表没命中就跳过。
     *
     * @param serverNode
     *            账号节点
     * @param query
     *            小写关键字
     */
    private void fillServer(DefaultMutableTreeNode serverNode, String query) {
        TreeServer server = (TreeServer) serverNode.getUserObject();
        serverNode.removeAllChildren();
        if (server.loading) {
            serverNode.add(new DefaultMutableTreeNode(LOADING));
            return;
        }
        if (server.failed) {
            serverNode.add(new DefaultMutableTreeNode(FAILED));
            return;
        }
        if (server.dbs == null) {
            return;
        }
        for (int i = 0; i < server.dbs.size(); i++) {
            TreeDb db = server.dbs.get(i);
            if (!showDb(db, query)) {
                continue;
            }
            DefaultMutableTreeNode dbNode = new DefaultMutableTreeNode(db);
            fillDb(dbNode, server, db, query);
            serverNode.add(dbNode);
        }
    }

    /**
     * 库名命中，或已加载的表名/注释命中。表还没加载时只看库名。
     *
     * @param db
     *            库
     * @param query
     *            小写关键字
     * @return 是否显示
     */
    private boolean showDb(TreeDb db, String query) {
        if (contains(db.name, query)) {
            return true;
        }
        if (db.tables == null) {
            return false;
        }
        for (int i = 0; i < db.tables.size(); i++) {
            if (matchesTable(db.tables.get(i), query)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 库节点下面挂加载状态，或只挂命中的表。父级命中不会把全部表放开。
     *
     * @param dbNode
     *            库节点
     * @param server
     *            账号
     * @param db
     *            库
     * @param query
     *            小写关键字
     */
    private void fillDb(DefaultMutableTreeNode dbNode, TreeServer server, TreeDb db, String query) {
        if (db.loading) {
            dbNode.add(new DefaultMutableTreeNode(LOADING));
            return;
        }
        if (db.failed) {
            dbNode.add(new DefaultMutableTreeNode(FAILED));
            return;
        }
        if (db.tables == null) {
            return;
        }
        DefaultMutableTreeNode group = new DefaultMutableTreeNode();
        for (int i = 0; i < db.tables.size(); i++) {
            JdbcClient.TableInfo info = db.tables.get(i);
            if (matchesTable(info, query)) {
                group.add(new DefaultMutableTreeNode(new TreeTable(server.configFor(db.name), info)));
            }
        }
        if (group.getChildCount() == 0) {
            return;
        }
        int matched = group.getChildCount();
        group.setUserObject(matched == db.tables.size() ? "表 " + matched : "表 " + matched + "/" + db.tables.size());
        dbNode.add(group);
    }

    /**
     * 有关键字时展开到命中的表，方便直接看见筛中的项。
     *
     * @param serverNode
     *            已挂上树的账号节点
     * @param query
     *            小写关键字
     */
    private void expandVisible(DefaultMutableTreeNode serverNode, String query) {
        if (serverNode.getChildCount() == 0) {
            return;
        }
        browseTree.expandPath(new TreePath(serverNode.getPath()));
        if (query.isEmpty()) {
            return;
        }
        for (int i = 0; i < serverNode.getChildCount(); i++) {
            DefaultMutableTreeNode dbNode = (DefaultMutableTreeNode) serverNode.getChildAt(i);
            if (dbNode.getChildCount() == 0) {
                continue;
            }
            DefaultMutableTreeNode group = (DefaultMutableTreeNode) dbNode.getChildAt(0);
            if (group.getChildCount() > 0) {
                browseTree.expandPath(new TreePath(group.getPath()));
            }
        }
    }

    /**
     * @param info
     *            表
     * @param query
     *            小写关键字，空串匹配任意名称
     * @return 表名或注释包含关键字
     */
    private static boolean matchesTable(JdbcClient.TableInfo info, String query) {
        return contains(info.getName(), query) || contains(info.getComment(), query);
    }

    /**
     * 重画账号节点。focus 不为空时把那个库展开到表名。
     *
     * @param serverNode
     *            账号节点
     * @param focus
     *            要展开的库，可以为 null
     */
    private void showServer(DefaultMutableTreeNode serverNode, TreeDb focus) {
        applyTreeFilter();
        if (serverNode.getParent() == null || serverNode.getChildCount() == 0) {
            return;
        }
        browseTree.expandPath(new TreePath(serverNode.getPath()));
        if (focus == null) {
            return;
        }
        DefaultMutableTreeNode dbNode = findChild(serverNode, focus);
        if (dbNode == null || dbNode.getChildCount() == 0) {
            return;
        }
        browseTree.expandPath(new TreePath(dbNode.getPath()));
        DefaultMutableTreeNode first = (DefaultMutableTreeNode) dbNode.getChildAt(0);
        if (first.getChildCount() > 0) {
            browseTree.expandPath(new TreePath(first.getPath()));
        }
    }

    /**
     * @param parent
     *            父节点
     * @param user
     *            子节点上的对象
     * @return 子节点，没有则 null
     */
    private DefaultMutableTreeNode findChild(DefaultMutableTreeNode parent, Object user) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            DefaultMutableTreeNode child = (DefaultMutableTreeNode) parent.getChildAt(i);
            if (child.getUserObject() == user) {
                return child;
            }
        }
        return null;
    }

    /**
     * @return 搜索框里的小写关键字
     */
    private String queryText() {
        return searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
    }

    /**
     * @param text
     *            原文
     * @param query
     *            已经转成小写的关键字
     * @return 是否包含
     */
    private static boolean contains(String text, String query) {
        return text != null && text.toLowerCase().contains(query);
    }

    /**
     * @param event
     *            鼠标事件
     */
    private void showTreeMenu(MouseEvent event) {
        if (!event.isPopupTrigger()) {
            return;
        }
        TreePath path = browseTree.getPathForLocation(event.getX(), event.getY());
        if (path == null || serverNode(path) == null) {
            return;
        }
        browseTree.setSelectionPath(path);
        Object last = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        JPopupMenu menu = new JPopupMenu();
        if (last instanceof TreeTable) {
            final TreeTable table = (TreeTable) last;
            item(menu, "打开数据", () -> openTable(table.config, table.info));
            item(menu, "查询此表", () -> openTableSql(table));
            menu.addSeparator();
        }
        item(menu, "新建查询", this::onNewQuery);
        item(menu, "执行SQL文件", () -> openSql(selectedConfig(), true));
        item(menu, "刷新", this::refreshSelected);
        item(menu, "测试连接", this::onTestConnection);
        item(menu, "关闭连接", this::onCloseConnection);
        menu.show(browseTree, event.getX(), event.getY());
    }

    /**
     * @param menu
     *            菜单
     * @param text
     *            文案
     * @param action
     *            点击
     */
    private static void item(JPopupMenu menu, String text, Runnable action) {
        JMenuItem menuItem = new JMenuItem(text);
        menuItem.addActionListener(e -> action.run());
        menu.add(menuItem);
    }

    /**
     * 单击账号列库，单击库列表明，单击表打开数据。
     *
     * @param event
     *            鼠标事件
     */
    private void onTreeClick(MouseEvent event) {
        TreePath path = browseTree.getPathForLocation(event.getX(), event.getY());
        if (path == null) {
            return;
        }
        Object last = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
        if (last instanceof TreeTable) {
            TreeTable table = (TreeTable) last;
            openTable(table.config, table.info);
            return;
        }
        if (FAILED.equals(last)) {
            retry(path);
            return;
        }
        if (last instanceof TreeDb) {
            DefaultMutableTreeNode serverNode = serverNode(path);
            TreeDb db = (TreeDb) last;
            if (db.tables != null) {
                showServer(serverNode, db);
                return;
            }
            loadDbTables(serverNode, db, false);
            return;
        }
        if (last instanceof TreeServer) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
            if (((TreeServer) last).dbs != null) {
                browseTree.expandPath(path);
                return;
            }
            loadDatabases(node, false);
            return;
        }
        if (!browseTree.isExpanded(path)) {
            browseTree.expandPath(path);
        }
    }

    /**
     * 失败占位再单击时，按它的父节点重试库列表或表列表。
     *
     * @param path
     *            失败节点的路径
     */
    private void retry(TreePath path) {
        DefaultMutableTreeNode parent = (DefaultMutableTreeNode) path.getParentPath().getLastPathComponent();
        Object user = parent.getUserObject();
        if (user instanceof TreeDb) {
            loadDbTables(serverNode(path), (TreeDb) user, true);
            return;
        }
        if (user instanceof TreeServer) {
            loadDatabases(parent, true);
        }
    }

    /** 选中库就刷新这张库的表，否则刷新账号下的库列表。 */
    private void refreshSelected() {
        DefaultMutableTreeNode node = serverNode(browseTree.getSelectionPath());
        if (node == null) {
            JOptionPane.showMessageDialog(owner, "请先选中一个连接", "提示", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        TreeDb db = dbOf(browseTree.getSelectionPath());
        if (db != null) {
            loadDbTables(node, db, true);
            return;
        }
        loadDatabases(node, true);
    }

    /**
     * 读取账号下的库。已有列表且不是强制刷新时只展开。
     *
     * @param serverNode
     *            账号节点
     * @param force
     *            true 时重新查询
     */
    private void loadDatabases(final DefaultMutableTreeNode serverNode, boolean force) {
        final TreeServer server = (TreeServer) serverNode.getUserObject();
        if (server.loading || (server.dbs != null && !force)) {
            return;
        }
        if (!ensureJars()) {
            return;
        }
        server.loading = true;
        server.failed = false;
        server.dbs = null;
        showServer(serverNode, null);
        showIdle(server.account, "正在读取库...");
        uiLog.info("连接 " + server.title + "，加载库列表...");
        new SwingWorker<List<String>, Void>() {
            @Override
            protected List<String> doInBackground() throws Exception {
                return jdbcClient.listDatabases(server.account, mysql());
            }

            @Override
            protected void done() {
                if (!serverNodes.contains(serverNode)) {
                    server.loading = false;
                    return;
                }
                try {
                    List<String> names = get();
                    server.loading = false;
                    server.failed = false;
                    server.alive = true;
                    server.dbs = new ArrayList<>();
                    for (int i = 0; i < names.size(); i++) {
                        server.dbs.add(new TreeDb(names.get(i)));
                    }
                    showServer(serverNode, null);
                    showIdle(server.account, "共 " + names.size() + " 个库");
                    uiLog.info("库列表加载完成，共 " + names.size() + " 个库");
                } catch (Exception e) {
                    server.loading = false;
                    server.alive = false;
                    server.failed = true;
                    server.dbs = null;
                    showServer(serverNode, null);
                    showIdle(server.account, "加载库失败");
                    showError("加载库失败", e);
                }
            }
        }.execute();
    }

    /**
     * 读取一个库里的表。
     *
     * @param serverNode
     *            账号节点
     * @param db
     *            库
     * @param force
     *            true 时重新查询
     */
    private void loadDbTables(final DefaultMutableTreeNode serverNode, final TreeDb db, boolean force) {
        final TreeServer server = (TreeServer) serverNode.getUserObject();
        if (db.loading || (db.tables != null && !force)) {
            return;
        }
        if (!ensureJars()) {
            return;
        }
        db.loading = true;
        db.failed = false;
        db.tables = null;
        showServer(serverNode, db);
        final ConnectionConfig config = server.configFor(db.name);
        showIdle(config, "正在读取表...");
        uiLog.info("连接 " + server.title + " / " + db.name + "，加载表列表...");
        new SwingWorker<List<JdbcClient.TableInfo>, Void>() {
            @Override
            protected List<JdbcClient.TableInfo> doInBackground() throws Exception {
                return jdbcClient.listTableInfos(config, mysql());
            }

            @Override
            protected void done() {
                if (!serverNodes.contains(serverNode)) {
                    db.loading = false;
                    return;
                }
                try {
                    List<JdbcClient.TableInfo> tables = get();
                    db.loading = false;
                    db.failed = false;
                    db.tables = tables;
                    server.alive = true;
                    showServer(serverNode, db);
                    showIdle(config, db.name + " 共 " + tables.size() + " 张表");
                    uiLog.info("表列表加载完成，共 " + tables.size() + " 张表");
                } catch (Exception e) {
                    db.loading = false;
                    db.failed = true;
                    db.tables = null;
                    showServer(serverNode, db);
                    showIdle(config, "加载表失败");
                    showError("加载表失败", e);
                }
            }
        }.execute();
    }

    /** 收起这个账号，并关掉它下面已经打开的页签。 */
    private void onCloseConnection() {
        DefaultMutableTreeNode node = serverNode(browseTree.getSelectionPath());
        if (node == null) {
            JOptionPane.showMessageDialog(owner, "请先选中一个连接", "提示", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        TreeServer server = (TreeServer) node.getUserObject();
        server.alive = false;
        server.loading = false;
        server.failed = false;
        server.dbs = null;
        showServer(node, null);
        browseTree.collapsePath(new TreePath(node.getPath()));
        closeAccount(server);
        if (workTabs.getTabCount() == 0) {
            paintStatus(server.account, "已关闭");
        }
        uiLog.info("关闭连接: " + server.title);
    }

    /** 编辑数据库连接，取消不改。 */
    private void onEditConnections() {
        String[] headers = {"别名", "地址", "端口", "用户", "密码", "库名"};
        String[][] rows = RowEdit.open(browseTree, "数据库连接", headers, grid(DbConfig.connectionRows()), 2, 1, 0);
        if (rows == null) {
            return;
        }
        DbConfig.setConnectionRows(rows);
        reloadConnectionTree();
    }

    /** 编辑 BLOB 规则，取消不改。下次查询按新规则解码。 */
    private void onEditRules() {
        String[] headers = {"表", "列", "消息"};
        String[][] rows = RowEdit.open(browseTree, "BLOB 规则", headers, grid(DbConfig.blobRows()), -1, 2, 0);
        if (rows == null) {
            return;
        }
        DbConfig.setBlobRows(rows);
        uiLog.info("BLOB 规则已更新，重新查询后生效");
    }

    /**
     * @param rows
     *            行
     * @return 二维数组
     */
    private static String[][] grid(List<String[]> rows) {
        String[][] data = new String[rows.size()][];
        for (int i = 0; i < rows.size(); i++) {
            data[i] = rows.get(i);
        }
        return data;
    }

    /** 测试当前选中的账号。成功后圆点变绿。 */
    private void onTestConnection() {
        ConnectionConfig config = needConfig();
        if (config == null || !ensureJars()) {
            return;
        }
        showIdle(config, "测试连接中...");
        uiLog.info("测试连接: " + config.getAlias());
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                jdbcClient.testConnection(config, mysql());
                return null;
            }

            @Override
            protected void done() {
                try {
                    get();
                    markAlive(config, true);
                    showIdle(config, "连接成功");
                    uiLog.info("连接成功: " + config.getAlias());
                    JOptionPane.showMessageDialog(owner, "连接成功", "提示", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception e) {
                    markAlive(config, false);
                    showIdle(config, "连接失败");
                    showError("连接失败", e);
                }
            }
        }.execute();
    }

    /**
     * @param config
     *            用来对上账号的连接
     * @param alive
     *            是否连通过
     */
    private void markAlive(ConnectionConfig config, boolean alive) {
        DefaultMutableTreeNode node = findServer(config);
        if (node == null) {
            return;
        }
        ((TreeServer) node.getUserObject()).alive = alive;
        if (node.getParent() != null) {
            ((DefaultTreeModel) browseTree.getModel()).nodeChanged(node);
        }
    }

    /** 重载 proto / mysql jar。 */
    private void onReloadProtoJar() {
        jarLoader.invalidateAll();
        jarsReady = false;
        uiLog.info("重载 proto / mysql jar...");
        if (ensureJars()) {
            JOptionPane.showMessageDialog(owner, "proto / mysql jar 已重载", "提示", JOptionPane.INFORMATION_MESSAGE);
        }
    }

    /**
     * @return 选中的库；没点到库时用账号配置里的默认库。没选中连接时提示并返回 null
     */
    private ConnectionConfig needConfig() {
        TreeServer server = serverOf(browseTree.getSelectionPath());
        if (server == null) {
            JOptionPane.showMessageDialog(owner, "请先选中一个连接", "提示", JOptionPane.INFORMATION_MESSAGE);
            return null;
        }
        TreeDb db = dbOf(browseTree.getSelectionPath());
        return db == null ? server.account : server.configFor(db.name);
    }

    /**
     * @return 选中节点对应的连接，没选中时 null，不弹窗
     */
    private ConnectionConfig selectedConfig() {
        TreeServer server = serverOf(browseTree.getSelectionPath());
        if (server == null) {
            return null;
        }
        TreeDb db = dbOf(browseTree.getSelectionPath());
        return db == null ? server.account : server.configFor(db.name);
    }

    /**
     * @param path
     *            路径
     * @return 这条路径上的账号节点
     */
    private DefaultMutableTreeNode serverNode(TreePath path) {
        while (path != null) {
            DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
            if (node.getUserObject() instanceof TreeServer) {
                return node;
            }
            path = path.getParentPath();
        }
        return null;
    }

    /**
     * @param path
     *            路径
     * @return 这条路径上的账号
     */
    private TreeServer serverOf(TreePath path) {
        DefaultMutableTreeNode node = serverNode(path);
        return node == null ? null : (TreeServer) node.getUserObject();
    }

    /**
     * @param path
     *            路径
     * @return 这条路径上的库，没有则 null
     */
    private TreeDb dbOf(TreePath path) {
        while (path != null) {
            Object user = ((DefaultMutableTreeNode) path.getLastPathComponent()).getUserObject();
            if (user instanceof TreeDb) {
                return (TreeDb) user;
            }
            path = path.getParentPath();
        }
        return null;
    }

    /**
     * @param config
     *            用来对上账号的连接
     * @return 账号节点，没有则 null
     */
    private DefaultMutableTreeNode findServer(ConnectionConfig config) {
        for (int i = 0; i < serverNodes.size(); i++) {
            DefaultMutableTreeNode child = serverNodes.get(i);
            if (((TreeServer) child.getUserObject()).sameAccount(config)) {
                return child;
            }
        }
        return null;
    }

    /** 一个数据库账号。地址、端口、用户、密码相同的配置合成这一项。 */
    private static final class TreeServer {
        /** 合成后的显示名 */
        private final String title;
        /** 凭证，库名是配置里的默认库 */
        private final ConnectionConfig account;
        /** 被合并进来的配置，用来沿用原来的别名 */
        private final List<ConnectionConfig> members;
        /** 正在拉库列表 */
        private boolean loading;
        /** 上次拉库失败 */
        private boolean failed;
        /** 最近一次连接成功 */
        private boolean alive;
        /** 已加载的库，未加载为 null */
        private List<TreeDb> dbs;

        /**
         * @param members
         *            同一账号的配置，至少一条
         */
        private TreeServer(List<ConnectionConfig> members) {
            this.members = members;
            this.account = members.get(0);
            this.title = titleOf(members);
        }

        /**
         * 打开某个库时优先用配置里同名库的别名，例如测试服 game。
         *
         * @param database
         *            库名
         * @return 带这个库名的连接
         */
        private ConnectionConfig configFor(String database) {
            for (int i = 0; i < members.size(); i++) {
                ConnectionConfig conn = members.get(i);
                if (database.equals(conn.getDatabase())) {
                    return conn;
                }
            }
            ConnectionConfig copy = account.forDatabase(database);
            copy.setAlias(title + "/" + database);
            return copy;
        }

        /**
         * @param config
         *            连接
         * @return 是否同一账号
         */
        private boolean sameAccount(ConnectionConfig config) {
            return BrowseModule.sameAccount(account, config);
        }

        @Override
        public String toString() {
            return title;
        }

        /**
         * 多条配置取别名的公共前缀，例如测试服game 和测试服pass 显示成测试服。
         *
         * @param group
         *            同一账号的配置
         * @return 显示名
         */
        private static String titleOf(List<ConnectionConfig> group) {
            if (group.size() == 1) {
                return group.get(0).getAlias();
            }
            String prefix = group.get(0).getAlias();
            for (int i = 1; i < group.size(); i++) {
                prefix = commonPrefix(prefix, group.get(i).getAlias());
            }
            while (prefix.length() > 0) {
                char tail = prefix.charAt(prefix.length() - 1);
                if (tail == '-' || tail == '_' || tail == ' ') {
                    prefix = prefix.substring(0, prefix.length() - 1);
                    continue;
                }
                break;
            }
            return prefix.length() >= 2 ? prefix : group.get(0).getHost();
        }

        /**
         * @param left
         *            别名
         * @param right
         *            别名
         * @return 公共前缀
         */
        private static String commonPrefix(String left, String right) {
            int count = Math.min(left.length(), right.length());
            int index = 0;
            while (index < count && left.charAt(index) == right.charAt(index)) {
                index++;
            }
            return left.substring(0, index);
        }
    }

    /** 账号下面的一个库。表清单缓存在这里。 */
    private static final class TreeDb {
        /** 库名 */
        private final String name;
        /** 正在拉表 */
        private boolean loading;
        /** 上次拉表失败 */
        private boolean failed;
        /** 已加载的表，未加载为 null */
        private List<JdbcClient.TableInfo> tables;

        /**
         * @param name
         *            库名
         */
        private TreeDb(String name) {
            this.name = name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    /** 表。 */
    private static final class TreeTable {
        /** 所属连接 */
        private final ConnectionConfig config;
        /** 表名和注释 */
        private final JdbcClient.TableInfo info;

        /**
         * @param config
         *            连接
         * @param info
         *            表
         */
        private TreeTable(ConnectionConfig config, JdbcClient.TableInfo info) {
            this.config = config;
            this.info = info;
        }

        @Override
        public String toString() {
            return info.getName();
        }
    }

    /** 连接带圆点，表名后面跟截断的注释。 */
    private static final class NavRenderer extends DefaultTreeCellRenderer {
        /** 注释在树上最多显示的字符数 */
        private static final int COMMENT_LIMIT = 16;

        @Override
        public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded,
            boolean leaf, int row, boolean hasFocus) {
            Object user = value instanceof DefaultMutableTreeNode
                ? ((DefaultMutableTreeNode) value).getUserObject() : value;
            String text = String.valueOf(user);
            String tip = null;
            boolean alive = false;
            if (user instanceof TreeServer) {
                TreeServer server = (TreeServer) user;
                alive = server.alive;
                text = (alive ? "●  " : "○  ") + server.title;
                tip = server.account.forDatabase("").summary();
            } else if (user instanceof TreeTable) {
                TreeTable table = (TreeTable) user;
                String comment = table.info.getComment();
                String brief = brief(comment);
                text = brief.isEmpty() ? table.info.getName() : table.info.getName() + "  " + brief;
                tip = comment.isEmpty() ? null : comment;
            }
            super.getTreeCellRendererComponent(tree, text, selected, expanded, leaf, row, hasFocus);
            setIcon(null);
            setToolTipText(tip);
            if (!selected && alive) {
                setForeground(ALIVE);
            }
            return this;
        }

        /**
         * @param comment
         *            完整注释
         * @return 树上的短注释
         */
        private static String brief(String comment) {
            if (comment == null) {
                return "";
            }
            String text = comment.trim();
            return text.length() <= COMMENT_LIMIT ? text : text.substring(0, COMMENT_LIMIT) + "...";
        }
    }
}

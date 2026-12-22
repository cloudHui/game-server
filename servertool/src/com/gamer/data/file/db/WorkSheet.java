package com.gamer.data.file.db;

/**
 * 数据库右侧一个可关闭页签：表数据或 SQL。
 */
interface WorkSheet {

    /**
     * @return 这个页签使用的连接，还没打开时可以是 null
     */
    ConnectionConfig config();

    /**
     * 页签被关掉时停掉还在跑的查询。
     */
    void dispose();

    /**
     * @return 底栏右侧的状态，不含地址
     */
    String statusText();

    /**
     * @return 页签悬停说明
     */
    String tip();
}

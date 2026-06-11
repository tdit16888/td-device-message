package org.td.message.util;

import cn.hutool.core.convert.Convert;

/**
 * @author : Zhang Hong Yang
 * @version : 1.0
 * @description : 数据库工具包
 * @since : 2025-07-31
 */
public class DataBaseUtils {

    public static String findInSet(Object var1, String var2) {
        String var = Convert.toStr(var1);
//        if (dataBasyType == DataBaseType.SQL_SERVER) {
//            // charindex(',100,' , ',0,100,101,') <> 0
//            return "charindex(',%s,' , ','+%s+',') <> 0".formatted(var, var2);
//        } else if (dataBasyType == DataBaseType.POSTGRE_SQL) {
//            // (select strpos(',0,100,101,' , ',100,')) <> 0
//            return "(select strpos(','||%s||',' , ',%s,')) <> 0".formatted(var2, var);
//        } else if (dataBasyType == DataBaseType.ORACLE) {
//            // instr(',0,100,101,' , ',100,') <> 0
//            return "instr(','||%s||',' , ',%s,') <> 0".formatted(var2, var);
//        }
        // find_in_set(100 , '0,100,101')
        return "find_in_set('%s' , %s) <> 0".formatted(var, var2);
    }
}

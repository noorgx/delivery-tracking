package delivery

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import org.flywaydb.core.Flyway
import java.sql.Connection
import java.sql.ResultSet
import javax.sql.DataSource

fun dataSource(url: String, user: String, password: String): HikariDataSource {
    val ds = HikariDataSource(HikariConfig().apply { jdbcUrl = url; username = user; this.password = password; maximumPoolSize = 20 })
    Flyway.configure().dataSource(ds).load().migrate()
    return ds
}

fun <T> DataSource.tx(block: (Connection) -> T): T = connection.use { c ->
    c.autoCommit = false
    try {
        block(c).also { c.commit() }
    } catch (e: Exception) {
        c.rollback(); throw e
    }
}

fun <T> Connection.query(sql: String, vararg args: Any?, map: (ResultSet) -> T): List<T> = prepareStatement(sql).use { st ->
    args.forEachIndexed { i, a -> st.setObject(i + 1, a) }
    st.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
}

fun Connection.update(sql: String, vararg args: Any?): Int = prepareStatement(sql).use { st ->
    args.forEachIndexed { i, a -> st.setObject(i + 1, a) }
    st.executeUpdate()
}

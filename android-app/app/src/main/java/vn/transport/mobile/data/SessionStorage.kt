package vn.transport.mobile.data

interface SessionStorage {
    fun read(): List<String>
    fun write(cookies: List<String>)
    fun clear()
}

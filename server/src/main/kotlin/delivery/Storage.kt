package delivery

import io.minio.BucketExistsArgs
import io.minio.MakeBucketArgs
import io.minio.MinioClient
import io.minio.PutObjectArgs
import io.minio.StatObjectArgs
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap

/** Proof-of-delivery photos. Keys are chosen by the phone (driver/job/photoId.jpg), so an upload retry overwrites itself. */
interface PhotoStore {
    fun put(key: String, bytes: ByteArray, contentType: String)
    fun exists(key: String): Boolean
}

class MemoryPhotoStore : PhotoStore {
    val objects = ConcurrentHashMap<String, ByteArray>()
    override fun put(key: String, bytes: ByteArray, contentType: String) { objects[key] = bytes }
    override fun exists(key: String) = objects.containsKey(key)
}

class MinioPhotoStore(endpoint: String, access: String, secret: String, private val bucket: String) : PhotoStore {
    private val client = MinioClient.builder().endpoint(endpoint).credentials(access, secret).build()
    init { if (!client.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) client.makeBucket(MakeBucketArgs.builder().bucket(bucket).build()) }
    override fun put(key: String, bytes: ByteArray, contentType: String) {
        client.putObject(PutObjectArgs.builder().bucket(bucket).`object`(key).stream(ByteArrayInputStream(bytes), bytes.size.toLong(), -1).contentType(contentType).build())
    }
    override fun exists(key: String) = runCatching { client.statObject(StatObjectArgs.builder().bucket(bucket).`object`(key).build()) }.isSuccess
}

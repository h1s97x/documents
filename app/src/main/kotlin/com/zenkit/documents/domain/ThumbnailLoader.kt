package com.zenkit.documents.domain

/** 为文档列表准备首页缩略图：返回本地图片文件路径，不支持或生成失败时返回 null。 */
interface ThumbnailLoader {
    suspend fun prepare(entry: DocumentEntry): String?
}

/** 默认空实现：不生成缩略图，列表回退到类型图标。 */
object NoThumbnailLoader : ThumbnailLoader {
    override suspend fun prepare(entry: DocumentEntry): String? = null
}

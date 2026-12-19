package org.contourgara.infrastructure

import org.hibernate.community.dialect.TiDBDialect
import org.hibernate.dialect.sequence.NoSequenceSupport
import org.hibernate.dialect.sequence.SequenceSupport
import org.hibernate.engine.jdbc.dialect.spi.DialectResolutionInfo
import org.hibernate.tool.schema.extract.internal.SequenceInformationExtractorNoOpImpl
import org.hibernate.tool.schema.extract.spi.SequenceInformationExtractor

// TiDBDialect をそのまま使わないのは、既存の採番テーブル (*_seq) を SEQUENCE とみなして nextval に失敗するため
class TableSequenceTiDBDialect(info: DialectResolutionInfo) : TiDBDialect(info) {
    override fun getSequenceSupport(): SequenceSupport = NoSequenceSupport.INSTANCE

    override fun getQuerySequencesString(): String? = null

    override fun getSequenceInformationExtractor(): SequenceInformationExtractor = SequenceInformationExtractorNoOpImpl.INSTANCE
}

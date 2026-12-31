package flow.ekart

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class ReleasesTest {
    private val name="Ekart-Flow-1.10.apk"
    private val asset=Asset(name,"https://github.com/$repo/releases/download/v1.10/$name",1048576)
    private val release=Release("v1.10","New features",listOf(asset),false,false)
    private fun check(r:Release)=candidate(codec.encodeToString(r),"1.2")

    @Test fun numericVersions(){
        assertEquals(release,check(release))
        assertTrue(versionNumber("1.2.1")>versionNumber("1.2"))
        assertNull(candidate(codec.encodeToString(release),"1.10"))
        assertNull(candidate(codec.encodeToString(release),"2.0"))
    }
    @Test fun requireStableWithNotes(){
        assertNull(check(release.copy(body=null)))
        assertNull(check(release.copy(draft=true)))
        assertNull(check(release.copy(prerelease=true)))
        assertNull(candidate("{}", "1.2"))
    }
    @Test fun onlyExpectedApk(){
        assertNull(check(release.copy(assets=emptyList())))
        assertNull(check(release.copy(assets=listOf(asset.copy(browser_download_url="https://example.org/$name")))))
        assertNull(check(release.copy(assets=listOf(asset.copy(size=0)))))
    }
    @Test fun publicReportExcludesPrivateFields(){
        val secret="PRIVATE1234"
        val log=Log(1234,0,40,secret,secret,0,1,"UnknownHostException $secret")
        val data=Ledger(parcels=listOf(Parcel(secret,secret)),logs=listOf(log))
        val summary=publicSummary(data,5,35,"1.2")
        assertFalse(summary.contains(secret))
        assertTrue(summary.contains("DNS"))
    }
}

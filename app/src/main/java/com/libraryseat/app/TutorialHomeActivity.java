package com.libraryseat.app;

import android.os.Bundle;

/**
 * 쁘띠의 사용 설명서용 홈. 실제 홈 화면을 그대로 쓰되 튜토리얼 가상 계정의 상태를 보여 준다.
 * 실제 홈 위에 따로 쌓여서, 튜토리얼이 끝나면 이 화면들만 닫고 실제 홈으로 돌아간다.
 */
public final class TutorialHomeActivity extends HomeActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // 앱이 다시 시작돼 가상 계정이 사라진 뒤 복원된 화면이면 바로 닫는다 (중간 진행은 저장하지 않는다)
        if (!Tutorial.active()) finish();
    }
}

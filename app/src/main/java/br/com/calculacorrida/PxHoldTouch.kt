package br.com.calculacorrida

import android.view.*

/** Own the initiating finger until release; a ScrollView must never steal an active PTT hold. */
internal class PxHoldTouch(private val tap:()->Boolean,private val press:()->Unit,private val release:()->Unit,private val toggle:()->Unit):View.OnTouchListener {
    private var pointer=MotionEvent.INVALID_POINTER_ID
    private var tapGesture=false
    override fun onTouch(view:View,event:MotionEvent):Boolean {
        fun finish(cancel:Boolean){
            if(pointer==MotionEvent.INVALID_POINTER_ID)return
            pointer=MotionEvent.INVALID_POINTER_ID;view.isPressed=false
            view.parent?.requestDisallowInterceptTouchEvent(false)
            if(cancel||!tapGesture)release()else toggle()
            if(!cancel)view.performClick()
        }
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN->{pointer=event.getPointerId(0);tapGesture=tap();view.parent?.requestDisallowInterceptTouchEvent(true);view.isPressed=true;view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);if(!tapGesture)press()}
            MotionEvent.ACTION_MOVE->{if(pointer!=MotionEvent.INVALID_POINTER_ID&&event.findPointerIndex(pointer)<0)finish(true)}
            MotionEvent.ACTION_POINTER_UP->{if(event.getPointerId(event.actionIndex)==pointer)finish(false)}
            MotionEvent.ACTION_UP->finish(false)
            MotionEvent.ACTION_CANCEL->finish(true)
        }
        return true
    }
}
